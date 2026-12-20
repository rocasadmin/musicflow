package musicflow.metadata;
import java.io.*;
import java.util.*;
public class MetadataTransportTest {
 static class Time implements MetadataTransport.Clock {long t;public long now(){return t;}public void sleep(long ms){t+=ms;}}
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args)throws Exception{
 Time t=new Time();List<Long> calls=new ArrayList<>();Queue<Integer> statuses=new ArrayDeque<>(Arrays.asList(200,503,200,404,429));
 MetadataTransport m=new MetadataTransport("MusicFlow/test (https://example.org)",t,(u,a)->{calls.add(t.t);int s=statuses.remove();return new MetadataTransport.Reply(s,"{}",s==429?60:0);});
 String a=MusicBrainzQuery.recordingSearch("a","b"),b=MusicBrainzQuery.recordingSearch("c","d");
 check(m.getJson(a).equals("{}"));check(m.getJson(a).equals("{}")&&calls.size()==1);
 check(m.getJson(b).equals("{}"));check(calls.get(1)>=1100);check(calls.get(2)-calls.get(1)>=2000);
 try{m.getJson("https://evil.example/ws/2/a");throw new AssertionError();}catch(IllegalArgumentException expected){}
 try{m.getJson(a+"x");throw new AssertionError();}catch(IOException expected){check(expected.getMessage().contains("404"));}
 try{m.getJson(a+"y");throw new AssertionError();}catch(IOException expected){check(expected.getMessage().contains("temporarily"));}
 check(calls.size()==5);System.out.println("9 checks passed");
 }
}
