package com.yibi.practice;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.Locale;

/** Recognizes font bytes independently of a chat provider's filename or MIME type. */
final class FontFile {
    private FontFile() {}
    static boolean isFontName(String name) {
        if(name==null)return false;
        String lower=name.toLowerCase(Locale.ROOT);
        return lower.endsWith(".ttf")||lower.endsWith(".otf");
    }
    static boolean isFontMime(String mime) {
        if(mime==null)return false;
        String value=mime.toLowerCase(Locale.ROOT).split(";",2)[0].trim();
        return value.equals("font/ttf")||value.equals("font/otf")
            ||value.equals("application/x-font-ttf")||value.equals("application/x-font-otf")
            ||value.equals("application/x-font-truetype")||value.equals("application/vnd.ms-opentype");
    }
    private static boolean sfnt(int signature) {
        return signature==0x00010000||signature==0x4f54544f||signature==0x74727565;
    }
    static boolean hasFontHeader(File file) throws IOException {
        if(file.length()<4)return false;
        try(RandomAccessFile input=new RandomAccessFile(file,"r")){return sfnt(input.readInt());}
    }
    static void validate(File file) throws IOException {
        try(RandomAccessFile input=new RandomAccessFile(file,"r")) {
            long length=input.length();
            if(length<12)throw new IOException("字体文件不完整，请先在 QQ 中下载完成");
            int signature=input.readInt();
            if(!sfnt(signature)) {
                if((signature>>>16)==0x504b)throw new IOException("这是 ZIP 压缩包，请先解压，再选择其中的 .ttf 或 .otf 文件");
                if(signature==0x774f4646||signature==0x774f4632)throw new IOException("这是网页字体，请下载 TTF 或 OTF 版本");
                throw new IOException("文件不是 TTF/OTF 字体；请确认下载的是字体文件，而非 GitHub 网页或压缩包");
            }
            int tables=input.readUnsignedShort();
            if(tables==0||12L+16L*tables>length)throw new IOException("字体文件不完整，表目录无法读取，请重新下载");
            input.seek(12);
            for(int i=0;i<tables;i++) {
                input.readInt();input.readInt();
                long offset=Integer.toUnsignedLong(input.readInt()),size=Integer.toUnsignedLong(input.readInt());
                if(offset>length||size>length-offset)throw new IOException("字体内容缺失，请重新下载完整的字体文件");
            }
        }
    }
}
