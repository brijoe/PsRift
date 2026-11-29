"""Host fault-injection for StreamWifiLock; not an Android power/latency test.
Compiles the actual class with tiny Android API doubles, without changing app sources.
"""
from pathlib import Path
import subprocess
import tempfile

root=Path(__file__).resolve().parents[1]
sources={
'android/content/Context.java':'''package android.content;
public class Context {
 public static final String WIFI_SERVICE="wifi";
 public Object service;
 public Context getApplicationContext(){return this;}
 public Object getSystemService(String name){return service;}
}
''',
'android/os/Build.java':'''package android.os;
public class Build {public static class VERSION {public static int SDK_INT=33;}}
''',
'android/net/wifi/WifiManager.java':'''package android.net.wifi;
public class WifiManager {
 public static final int WIFI_MODE_FULL_LOW_LATENCY=4,WIFI_MODE_FULL_HIGH_PERF=3;
 public WifiLock last;public int created,mode;public boolean failCreate;
 public WifiLock createWifiLock(int mode,String tag){
  if(failCreate)throw new SecurityException("test");
  created++;this.mode=mode;return last=new WifiLock();
 }
 public static class WifiLock {
  public boolean held,referenceCounted=true,failRelease;
  public int acquires,releases;
  public void setReferenceCounted(boolean value){referenceCounted=value;}
  public void acquire(){held=true;acquires++;}
  public boolean isHeld(){return held;}
  public void release(){releases++;if(failRelease)throw new IllegalStateException("test");held=false;}
 }
}
''',
'StreamWifiLockTest.java':'''import android.content.Context;
import android.net.wifi.WifiManager;
import android.os.Build;
import io.github.brijoe.psrift.stream.StreamWifiLock;
public final class StreamWifiLockTest {
 static int checks;
 static void check(boolean value,String label){checks++;if(!value)throw new AssertionError(label);}
 public static void main(String[] args){
  Context c=new Context();StreamWifiLock lease=new StreamWifiLock(c);
  check(!lease.acquire(),"missing service fails safely");check(!lease.isHeld(),"missing service not held");
  WifiManager manager=new WifiManager();c.service=manager;
  check(lease.acquire(),"acquired");check(lease.isHeld(),"reports actual held");
  check(manager.mode==WifiManager.WIFI_MODE_FULL_LOW_LATENCY,"API29+ low latency");
  check(!manager.last.referenceCounted,"non-reference-counted");
  check(lease.acquire()&&manager.created==1&&manager.last.acquires==1,"repeated acquire idempotent");
  WifiManager.WifiLock first=manager.last;
  lease.release();lease.release();check(first.releases==1&&!lease.isHeld(),"repeated release idempotent");
  Build.VERSION.SDK_INT=28;
  check(lease.acquire()&&manager.mode==WifiManager.WIFI_MODE_FULL_HIGH_PERF,"pre29 high performance");lease.release();
  manager.failCreate=true;check(!lease.acquire()&&!lease.isHeld(),"permission failure degrades safely");
  lease.release();manager.failCreate=false;
  check(lease.acquire(),"can reacquire after failed attempt");
  manager.last.failRelease=true;lease.release();check(!lease.isHeld(),"release exception does not retain owner");
  System.out.println("PASS: "+checks+" host WiFi lock ownership checks. Platform grants and stream quality are not verified.");
 }
}
'''
}
with tempfile.TemporaryDirectory(prefix='PsRiftWifiLock-') as temp:
 base=Path(temp)
 for name,text in sources.items():
  p=base/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text)
 actual=root/'android/app/src/main/java/io/github/brijoe/psrift/stream/StreamWifiLock.java'
 subprocess.run(['javac','-d',str(base)]+[str(base/name) for name in sources]+[str(actual)],check=True)
 subprocess.run(['java','-ea','-cp',str(base),'StreamWifiLockTest'],check=True)
