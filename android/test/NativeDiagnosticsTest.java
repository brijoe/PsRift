import io.github.brijoe.psrift.stream.NativeDiagnostics;
public final class NativeDiagnosticsTest {
 public static void main(String[] args){
  NativeDiagnostics d=new NativeDiagnostics();int count=0;
  if(d.snapshot()!=null)throw new AssertionError();count++;
  d.sample(new long[8]);if(d.snapshot()!=null)throw new AssertionError();count++;
  long[] sample=new long[16];sample[0]=100;sample[1]=4;sample[2]=960;sample[9]=12000;
  d.sample(sample);sample[1]=999;
  if(d.snapshot()[1]!=4)throw new AssertionError("caller alias");count++;
  long[] returned=d.snapshot();returned[1]=999;
  if(d.snapshot()[1]!=4)throw new AssertionError("output alias");count++;
  sample[0]=-1;d.sample(sample);if(d.snapshot()[0]!=100)throw new AssertionError();count++;
  if(!d.format(false).contains("12.00"))throw new AssertionError();count++;
  if(!d.format(true).contains("欠载"))throw new AssertionError();count++;
  long[] experimental=new long[20];experimental[0]=200;experimental[16]=960;experimental[17]=2;experimental[18]=40;experimental[19]=2;
  d.sample(experimental);if(d.snapshot().length!=20||!d.format(false).contains("960"))throw new AssertionError("schema2 evidence missing");count++;
  experimental[19]=3;d.sample(experimental);if(d.snapshot()[19]!=2)throw new AssertionError("unknown schema accepted");count++;
  NativeDiagnostics interval=new NativeDiagnostics();long[] a=new long[16];a[0]=1000000;a[1]=10;a[2]=100;
  interval.sample(a,1000);if(interval.stale(2000))throw new AssertionError("fresh marked stale");count++;
  if(!interval.stale(3501)||!interval.format(false,3501).contains("stale"))throw new AssertionError("stale disguised as live");count++;
  long[] b=a.clone();b[0]=1500000;b[1]=13;b[2]=196;interval.sample(b,1500);
  if(!interval.format(false,1600).contains("underruns 3"))throw new AssertionError("interval delta");count++;
  b[0]=2000000;b[1]=1;b[2]=2;interval.sample(b,2000);
  if(!interval.format(false,2100).contains("Collecting"))throw new AssertionError("reset emitted negative delta");count++;
  if(!interval.stale(1900))throw new AssertionError("backward local clock");count++;
  interval.sample(b,9000);if(!interval.stale(9000))throw new AssertionError("repeated native timestamp refreshed stale data");count++;
  System.out.println("NativeDiagnosticsTest: "+count+" checks passed");
 }
}
