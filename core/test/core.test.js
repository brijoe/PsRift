import test from 'node:test';
import assert from 'node:assert/strict';
import { ACTIONS as A, STATES as S, createInitialState, reduce } from '../src/state-machine.js';
import { createTranslator } from '../src/i18n.js';
import { createSessionController } from '../src/controller.js';
import { SimulatedSession, createPlatformPort } from '../src/session-port.js';
const next = (s, type, extra = {}) => reduce(s, {type, ...extra}).state;
function harness() {
  let emit;
  const calls = [];
  const controller = createSessionController({ createSession: onEvent => {
    emit = onEvent;
    return { simulation: false, connect: x => calls.push(['connect', x]), disconnect: x => calls.push(['disconnect', x]), sendInput: x => calls.push(['input', x]), neutralizeInput: () => calls.push(['neutral']), dispose: () => calls.push(['dispose']) };
  }});
  const send = (type, extra = {}) => emit({type, generation: controller.getState().generation, ...extra});
  return {controller, calls, send, emit: x => emit(x)};
}
test('shared bilingual copy resolves and interpolates', () => {
  assert.equal(createTranslator('zh-CN')('connecting', {console:'客厅 PS5'}), '正在连接 客厅 PS5');
  assert.equal(createTranslator('en')('connecting', {console:'PS5'}), 'Connecting to PS5');
});
test('connected event unlocks input; stale events after cancellation and retry cannot resurrect a session', () => {
  const {controller:c, send, emit} = harness();
  c.dispatch({type:A.CONNECT});const old=c.getState().generation;
  c.dispatch({type:A.CANCEL});assert.equal(c.getState().state,S.STOPPING);
  emit({type:'streaming',generation:old});assert.equal(c.getState().state,S.STOPPING);
  send('ended');assert.equal(c.getState().state,S.ENDED);assert.equal(c.getState().inputLocked,true);
  c.dispatch({type:A.RETRY});emit({type:'error',generation:old,code:'timeout'});assert.equal(c.getState().state,S.CONNECTING);
  send('streaming');assert.equal(c.getState().state,S.STREAMING);assert.equal(c.getState().inputLocked,false);
});
test('panel blocks input, Back returns from nested panels, and closing restores gameplay',()=>{
  const {controller:c,send,calls}=harness();c.dispatch({type:A.CONNECT});send('streaming');
  assert.equal(c.sendInput({button:'cross',phase:'pressed'}),true);
  c.dispatch({type:A.OPEN_PANEL});assert.equal(c.sendInput({button:'cross',phase:'pressed'}),false);
  assert.deepEqual(calls.at(-1),['neutral']);c.dispatch({type:A.TOUCHPAD});c.dispatch({type:A.BACK});assert.equal(c.getState().panel,'quick');
  c.dispatch({type:A.BACK});assert.equal(c.getState().panel,null);assert.equal(c.getState().inputLocked,false);
});
test('rest requires explicit second confirmation and success is not assumed before backend ended',()=>{
  const {controller:c,send,calls}=harness();c.dispatch({type:A.CONNECT});send('streaming');
  assert.ok(c.dispatch({type:A.CONFIRM_REST}).error);assert.ok(c.dispatch({type:A.DISCONNECT}).error);
  c.dispatch({type:A.OPEN_END});c.dispatch({type:A.REQUEST_REST});assert.equal(c.getState().panel,'rest-confirm');
  assert.equal(calls.filter(x=>x[0]==='disconnect').length,0);
  c.dispatch({type:A.BACK});assert.equal(c.getState().panel,'end');c.dispatch({type:A.REQUEST_REST});c.dispatch({type:A.CONFIRM_REST});
  assert.equal(c.getState().state,S.STOPPING);assert.equal(calls.at(-1)[1].rest,true);send('ended');assert.equal(c.getState().state,S.ENDED);
});
test('normal disconnect never requests rest and suspend releases inputs',()=>{
  const {controller:c,send,calls}=harness();c.dispatch({type:A.CONNECT});send('streaming');c.dispatch({type:A.OPEN_END});c.dispatch({type:A.DISCONNECT});
  assert.equal(calls.at(-1)[1].rest,false);send('ended');c.dispatch({type:A.RETRY});send('streaming');c.dispatch({type:A.SUSPEND});
  assert.equal(calls.at(-1)[1].rest,false);assert.equal(c.getState().inputLocked,true);
});
test('progress is monotonic and language/picture changes preserve session generation',()=>{
  let s=next(createInitialState(),A.CONNECT);s=next(s,A.SESSION_EVENT,{event:{type:'progress',generation:s.generation,stage:2}});
  s=next(s,A.SESSION_EVENT,{event:{type:'progress',generation:s.generation,stage:0}});assert.equal(s.stage,2);
  const generation=s.generation;s=next(s,A.SET_LANGUAGE,{language:'zh-CN'});s=next(s,A.SET_PICTURE,{picture:'sharp'});
  assert.equal(s.generation,generation);assert.equal(s.language,'zh-CN');assert.equal(s.picture,'sharp');
  assert.ok(reduce(s,{type:A.SET_PICTURE,picture:'invalid'}).error);
});
test('port validation and backend exceptions become safe errors',()=>{
  assert.throws(()=>createPlatformPort({simulation:true}),/Missing/);
  const c=createSessionController({createSession:()=>({simulation:false,connect(){throw new Error('secret-token')},disconnect(){},sendInput(){},neutralizeInput(){},dispose(){}})});
  c.dispatch({type:A.CONNECT});assert.equal(c.getState().state,S.ERROR);assert.equal(c.getState().error,'backend');assert.ok(!JSON.stringify(c.getState()).includes('secret-token'));
});
test('async backend rejection does not become an unhandled rejection or corrupt later state',async()=>{
  const c=createSessionController({createSession:()=>({simulation:false,connect:()=>Promise.reject(new Error('private')),disconnect(){},sendInput(){},neutralizeInput(){},dispose(){}})});
  c.dispatch({type:A.CONNECT});await Promise.resolve();assert.equal(c.getState().state,S.ERROR);
});
test('dispose is idempotent and ignores late events',()=>{
  const {controller:c,calls,send}=harness();c.dispatch({type:A.CONNECT});const before=c.getState();c.dispose();c.dispose();send('streaming');
  assert.equal(c.getState(),before);assert.ok(c.dispatch({type:A.RETRY}).error);assert.equal(calls.filter(x=>x[0]==='dispose').length,1);
});
test('simulation uses generation plus private run token and stops queued work on cancellation',()=>{
  const timers=new Map();let id=0;const events=[];
  const session=new SimulatedSession({onEvent:e=>events.push(e),setTimer:fn=>{timers.set(++id,fn);return id},clearTimer:n=>timers.delete(n)});
  session.connect({generation:1});const stale=[...timers.values()][0];session.disconnect({generation:2});stale();
  assert.deepEqual(events.map(x=>x.type),['progress','ended']);assert.equal(timers.size,0);
});
