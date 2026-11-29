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
  System.out.println("NativeDiagnosticsTest: "+count+" checks passed");
 }
}
