// SPDX-License-Identifier: AGPL-3.0-only
package io.github.brijoe.psrift.stream;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Only the two shortcut keys wait; all other key lifecycles remain immediate. */
public final class StreamChordArbiter {
    public interface Scheduler { Object schedule(Runnable task, long delayMillis); void cancel(Object token); }
    public interface Output { void key(int deviceId, int code, boolean down); void openMenu(); }
    private static final class Key {
        final int device, code;
        Key(int device, int code) { this.device=device; this.code=code; }
        @Override public boolean equals(Object other) { return other instanceof Key && ((Key)other).device==device && ((Key)other).code==code; }
        @Override public int hashCode() { return 31*device+code; }
    }
    private final int first, second;
    private final Scheduler scheduler;
    private final Output output;
    private final Set<Key> held=new HashSet<>(), forwarded=new HashSet<>(), consumed=new HashSet<>();
    private static final class Pending { Object timer; }
    private final Map<Key,Pending> pending=new HashMap<>();
    public StreamChordArbiter(int first,int second,Scheduler scheduler,Output output) {
        this.first=first;this.second=second;this.scheduler=scheduler;this.output=output;
    }
    public void key(int device,int code,boolean down) {
        Key key=new Key(device,code);
        if(!down) {
            if(!held.remove(key))return;
            if(consumed.remove(key))return;
            Pending timer=pending.remove(key);
            if(timer!=null) { scheduler.cancel(timer.timer); output.key(device,code,true); output.key(device,code,false); return; }
            if(forwarded.remove(key))output.key(device,code,false);
            return;
        }
        if(!held.add(key))return;
        if(code!=first && code!=second) { forwarded.add(key);output.key(device,code,true);return; }
        Key partner=new Key(device,code==first?second:first);
        if(pending.containsKey(partner)&&held.contains(partner)) {
            scheduler.cancel(pending.remove(partner).timer);consumed.add(partner);consumed.add(key);output.openMenu();return;
        }
        Pending candidate=new Pending();pending.put(key,candidate);
        candidate.timer=scheduler.schedule(()->{
            if(pending.get(key)==candidate&&held.contains(key)&&!consumed.contains(key)) {
                pending.remove(key);forwarded.add(key);output.key(device,code,true);
            }
        },70);
    }
    public void reset() {
        for(Pending timer:pending.values())scheduler.cancel(timer.timer);
        pending.clear();held.clear();consumed.clear();
        Set<Key> release=new HashSet<>(forwarded);forwarded.clear();
        for(Key key:release)output.key(key.device,key.code,false);
    }
}
