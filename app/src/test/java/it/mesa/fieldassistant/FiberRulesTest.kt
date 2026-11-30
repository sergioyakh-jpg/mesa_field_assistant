package it.mesa.fieldassistant
import org.junit.Test
import org.junit.Assert.*
class FiberRulesTest {
 @Test fun sequenceAndMarks(){val c=FiberRules.Cable("N",72,2,36);assertEquals("Rosso",FiberRules.at(c,1).name);assertEquals("Blu",FiberRules.at(c,5).name);assertEquals("Nero",FiberRules.at(c,7).name);assertEquals("Arancione",FiberRules.at(c,9).name);assertEquals("Grigio",FiberRules.at(c,12).name);assertEquals(1,FiberRules.at(c,13).marks);assertTrue(FiberRules.at(c,19).transparent);assertEquals(2,FiberRules.at(c,31).marks);assertTrue(FiberRules.at(c,31).transparent);assertEquals(2,FiberRules.at(c,37).tube)}
 @Test fun cable192(){val c=FiberRules.Cable("N",192,8,24);assertEquals(145,FiberRules.number(c,7,1));assertEquals(7,FiberRules.at(c,153).tube);assertEquals("Arancione",FiberRules.at(c,153).name);assertEquals("Blu · tacca singola",FiberRules.at(c,161).name)}
 @Test fun mappingAndTray(){val a=FiberRules.Cable("N",96,4,24);val b=FiberRules.Cable("C",24,2,12);val r=FiberRules.range(a,b,1,5,3,emptySet(),emptySet());assertEquals(3,r.size);assertEquals(5,r[0].target);assertEquals(7,r[2].target);assertTrue(FiberRules.tray(9).contains("Cartella 2 · quartina 1 · pos. 1 Rosso"))}
 @Test(expected=IllegalArgumentException::class) fun duplicate(){val a=FiberRules.Cable("N",24,2,12);FiberRules.range(a,a,1,5,3,setOf(2),emptySet())}
 @Test(expected=IllegalArgumentException::class) fun duplicateTarget(){val a=FiberRules.Cable("N",24,2,12);FiberRules.range(a,a,1,5,3,emptySet(),setOf(6))}
 @Test(expected=IllegalArgumentException::class) fun overflow(){val a=FiberRules.Cable("N",24,2,12);FiberRules.range(a,a,23,5,3,emptySet(),emptySet())}
 @Test(expected=IllegalArgumentException::class) fun incorrectCable(){FiberRules.Cable("N",24,3,12)}
}
