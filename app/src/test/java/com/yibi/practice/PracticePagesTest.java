package com.yibi.practice;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import java.io.File;
import java.nio.file.Files;
import java.util.List;
import static org.junit.Assert.*;

public class PracticePagesTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    @Test public void fontsUseDifferentInkFilesAndPreserveBookResetPrefix(){
        String a=PracticePages.prefix("book","wenkai","text",0,6),b=PracticePages.prefix("book","system","text",0,6);
        assertNotEquals(a,b);assertTrue(a.startsWith("book_"));assertEquals("book_0_6",PracticePages.legacyPrefix("book","text",0,6));
    }
    @Test public void legacyInkOnlyAppearsForItsOriginalFont() throws Exception {
        File legacy=temp.newFile("book_0_6_0.json"),current=new File(temp.getRoot(),"new.json");
        assertEquals(legacy,PracticePages.source(current,legacy,"wenkai","wenkai"));
        assertEquals(current,PracticePages.source(current,legacy,"system","wenkai"));assertTrue(legacy.exists());
    }
    @Test public void resetMarkersAndAtomicBackupsNeverReloadOldInk() throws Exception {
        File legacy=temp.newFile("legacy.json"),current=new File(temp.getRoot(),"new.json");
        Files.write(current.toPath(),"[]".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertEquals(current,PracticePages.source(current,legacy,"wenkai","wenkai"));
        assertTrue(current.delete());Files.write(new File(current.getPath()+".bak").toPath(),"[]".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertEquals(current,PracticePages.source(current,legacy,"wenkai","wenkai"));
    }
    @Test public void findsWordsAcrossPagesAndIgnoresPunctuation(){
        int[] chars="天地玄黄宇宙洪荒日月盈昃".codePoints().toArray();
        List<PracticePages.Hit> hits=PracticePages.find(chars,"黄，宇宙",4,20);
        assertEquals(1,hits.size());assertEquals(3,hits.get(0).index);assertEquals(0,hits.get(0).page);
        assertEquals(1,PracticePages.find(chars,"洪荒",4,20).get(0).page);
    }
    @Test public void astralHanUsesCharacterIndexInsteadOfUtf16Offset(){
        int[] chars="天\uD840\uDC00地玄\uD840\uDC00".codePoints().toArray();
        List<PracticePages.Hit> hits=PracticePages.find(chars,"\uD840\uDC00",2,20);
        assertEquals(2,hits.size());assertEquals(1,hits.get(0).index);assertEquals(4,hits.get(1).index);assertEquals(2,hits.get(1).page);
        assertEquals("\uD840\uDC00地",PracticePages.preview(chars,1,3));
    }
    @Test public void limitsOverlappingMatchesAndRejectsEmptyQuery(){
        int[] chars="人人人人".codePoints().toArray();List<PracticePages.Hit> hits=PracticePages.find(chars,"人人",2,2);
        assertEquals(2,hits.size());assertEquals(1,hits.get(1).index);assertTrue(PracticePages.find(chars,"，",2,20).isEmpty());
    }
}
