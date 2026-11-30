package com.yibi.practice;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import static org.junit.Assert.*;

public class FontFileTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    private File file(byte[] bytes) throws IOException {
        File file=temp.newFile();Files.write(file.toPath(),bytes);return file;
    }
    private byte[] container(int signature) {
        return ByteBuffer.allocate(32).putInt(signature).putShort((short)1)
            .put(new byte[6]).putInt(0x636d6170).putInt(0).putInt(28).putInt(4).putInt(0).array();
    }
    @Test public void recognizesOpaqueSharedFontByBytes() throws Exception {
        File file=file(container(0x00010000));assertTrue(FontFile.hasFontHeader(file));FontFile.validate(file);
        File otf=file(container(0x4f54544f));assertTrue(FontFile.hasFontHeader(otf));FontFile.validate(otf);
    }
    @Test public void recognizesUppercaseExtensionsAndProviderMime() {
        assertTrue(FontFile.isFontName("田英章.TTF"));assertTrue(FontFile.isFontName("楷体.OTF"));
        assertTrue(FontFile.isFontMime("application/x-font-truetype"));
        assertTrue(FontFile.isFontMime("font/otf; charset=binary"));
        assertFalse(FontFile.isFontName("font.ttf.zip"));assertFalse(FontFile.isFontMime("application/octet-stream"));
    }
    @Test public void rejectsZipDisguisedAsTtfWithHelpfulMessage() throws Exception {
        try{FontFile.validate(file(ByteBuffer.allocate(20).putInt(0x504b0304).array()));fail();}
        catch(IOException expected){assertTrue(expected.getMessage().contains("解压"));}
    }
    @Test public void rejectsGithubHtml() throws Exception {
        File html=file("<!DOCTYPE html><html>GitHub</html>".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertFalse(FontFile.hasFontHeader(html));
        try{FontFile.validate(html);fail();}catch(IOException expected){assertTrue(expected.getMessage().contains("GitHub"));}
    }
    @Test public void rejectsTruncatedTableWithoutOverflow() throws Exception {
        byte[] bytes=container(0x00010000);ByteBuffer.wrap(bytes).putInt(20,0xfffffff0).putInt(24,100);
        try{FontFile.validate(file(bytes));fail();}catch(IOException expected){assertTrue(expected.getMessage().contains("缺失"));}
    }
}
