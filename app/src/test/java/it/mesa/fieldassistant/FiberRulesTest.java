package it.mesa.fieldassistant;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;
public class FiberRulesTest {
 @Test public void sequenceAndMarks(){
  FiberRules.Cable c=new FiberRules.Cable("N-1",72,2,36);
  assertEquals("Rosso",FiberRules.at(c,1).name);
  assertEquals("Blu",FiberRules.at(c,5).name);
  assertEquals("Nero",FiberRules.at(c,7).name);
  assertEquals("Arancione",FiberRules.at(c,9).name);
  assertEquals("Grigio",FiberRules.at(c,12).name);
  assertEquals(1,FiberRules.at(c,13).marks);
  assertTrue(FiberRules.at(c,19).transparent);
  assertEquals(2,FiberRules.at(c,31).marks);
  assertTrue(FiberRules.at(c,31).transparent);
  assertEquals(2,FiberRules.at(c,37).tube);
  assertEquals(1,FiberRules.at(c,37).position);
 }
 @Test public void cable192(){
  FiberRules.Cable c=new FiberRules.Cable("N-192",192,8,24);
  assertEquals(145,FiberRules.number(c,7,1));
  assertEquals(7,FiberRules.at(c,153).tube);
  assertEquals("Arancione",FiberRules.at(c,153).name);
  assertEquals("Blu · tacca singola",FiberRules.at(c,161).name);
 }
 @Test public void mappingAndTray(){
  FiberRules.Cable a=new FiberRules.Cable("N-1",96,4,24),b=new FiberRules.Cable("C1",24,2,12);
  List<FiberRules.Pair> r=FiberRules.range(a,b,1,5,3,new HashSet<>(),new HashSet<>());
  assertEquals(3,r.size()); assertEquals(5,r.get(0).target); assertEquals(7,r.get(2).target);
  assertTrue(FiberRules.tray(9).contains("Cartella 2 · quartina 1 · pos. 1 Rosso"));
 }
 @Test(expected=IllegalArgumentException.class) public void duplicate(){
  FiberRules.Cable a=new FiberRules.Cable("N",24,2,12);
  FiberRules.range(a,a,1,5,3,Collections.singleton(2),Collections.emptySet());
 }
 @Test(expected=IllegalArgumentException.class) public void duplicateTarget(){
  FiberRules.Cable a=new FiberRules.Cable("N",24,2,12);
  FiberRules.range(a,a,1,5,3,Collections.emptySet(),Collections.singleton(6));
 }
 @Test(expected=IllegalArgumentException.class) public void overflow(){
  FiberRules.Cable a=new FiberRules.Cable("N",24,2,12);
  FiberRules.range(a,a,23,5,3,Collections.emptySet(),Collections.emptySet());
 }
 @Test(expected=IllegalArgumentException.class) public void incorrectCable(){new FiberRules.Cable("N",24,3,12);}
}
