package com.yibi.practice;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.Set;
import static org.junit.Assert.*;

public class PracticeResetTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    private File ink() throws IOException { return temp.newFolder("ink"); }
    private File file(File dir,String name) throws IOException {
        File file=new File(dir,name);
        Files.write(file.toPath(),"old ink".getBytes(StandardCharsets.UTF_8));
        return file;
    }
    @Test public void currentPageLeavesOtherPagesAndModesAlone() throws Exception {
        File dir=ink(),current=file(dir,"basic_0_6_0.json");
        file(dir,"basic_0_6_0.json.bak");file(dir,"basic_0_6_0.json.new");
        File next=file(dir,"basic_0_6_1.json"),otherMode=file(dir,"basic_1_6_0.json");
        Set<File> targets=PracticeReset.targets(dir,PracticeReset.PAGE,"basic",current,Collections.emptyList());
        assertEquals(Collections.singleton(current),targets);
        assertFalse(targets.contains(next));assertFalse(targets.contains(otherMode));
    }
    @Test public void bookScopeIncludesAllModesAndPendingPagesButNotOtherBooks() throws Exception {
        File dir=ink(),current=file(dir,"basic_0_6_0.json");
        File alternate=file(dir,"basic_2_8_5.json");
        file(dir,"basic2_0_6_0.json");file(dir,"luo_0_6_0.json");
        File pending=new File(dir,"basic_1_4_9.json");
        Set<File> targets=PracticeReset.targets(dir,PracticeReset.BOOK,"basic",current,Arrays.asList(pending));
        assertEquals(3,targets.size());assertTrue(targets.contains(current));
        assertTrue(targets.contains(alternate));assertTrue(targets.contains(pending));
    }
    @Test public void allScopeOnlyResetsInkAndIncludesBackupOnlyAndPendingFiles() throws Exception {
        File dir=ink(),current=file(dir,"basic_0_6_0.json");
        file(dir,"luo_1_8_9.json.bak");
        File nonInk=file(dir,"readme.txt");
        File books=temp.newFolder("books"),source=file(books,"custom.data");
        File pending=new File(dir,"custom_original_0.json");
        PracticeReset.Result result=PracticeReset.apply(dir,PracticeReset.ALL,"basic",current,
            Arrays.asList(pending,source),f->Files.write(f.toPath(),"[]".getBytes(StandardCharsets.UTF_8)));
        assertEquals(3,result.cleared.size());assertTrue(result.failed.isEmpty());
        for(File target:result.cleared)assertEquals("[]",new String(Files.readAllBytes(target.toPath()),StandardCharsets.UTF_8));
        assertEquals("old ink",new String(Files.readAllBytes(source.toPath()),StandardCharsets.UTF_8));
        assertEquals("old ink",new String(Files.readAllBytes(nonInk.toPath()),StandardCharsets.UTF_8));
    }
    @Test public void failedWritesAreReportedAndDoNotClearTheirRecords() throws Exception {
        File dir=ink(),current=file(dir,"basic_0_6_0.json"),other=file(dir,"luo_0_6_0.json");
        PracticeReset.Result result=PracticeReset.apply(dir,PracticeReset.ALL,"basic",current,Collections.emptyList(),f->{
            if(f.equals(current))throw new IOException("disk failure");
            Files.write(f.toPath(),"[]".getBytes(StandardCharsets.UTF_8));
        });
        assertEquals(Collections.singleton(current),result.failed);
        assertEquals(Collections.singleton(other),result.cleared);
        assertEquals("old ink",new String(Files.readAllBytes(current.toPath()),StandardCharsets.UTF_8));
    }
    @Test(expected=IllegalArgumentException.class) public void rejectsUnknownScope() throws Exception {
        File dir=ink();PracticeReset.targets(dir,99,"basic",new File(dir,"basic_0_6_0.json"),Collections.emptyList());
    }
}
