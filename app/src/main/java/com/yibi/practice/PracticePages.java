package com.yibi.practice;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

final class PracticePages {
    static String layout(String kind,int mode,int cols){return kind.equals("text")?mode+"_"+cols:kind.equals("blank")?"blank_"+cols:"original";}
    static String legacyPrefix(String book,String kind,int mode,int cols){return book+"_"+layout(kind,mode,cols);}
    static String prefix(String book,String font,String kind,int mode,int cols){return book+"_font-"+font+"_"+layout(kind,mode,cols);}
    static boolean saved(File file){return file.exists()||new File(file.getPath()+".bak").exists();}
    static File source(File current,File legacy,String font,String owner){return saved(current)||!font.equals(owner)?current:legacy;}
    static String preview(int[] chars,int start,int end){StringBuilder text=new StringBuilder();for(int i=Math.max(0,start);i<Math.min(chars.length,end);i++)text.appendCodePoint(chars[i]);return text.toString();}
    static final class Hit {
        final int index,page;final String context;
        Hit(int index,int capacity,int[] chars){this.index=index;page=index/capacity;context=preview(chars,index-5,index+15);}
    }
    static List<Hit> find(int[] chars,String query,int capacity,int limit){
        List<Hit> hits=new ArrayList<>();StringBuilder needle=new StringBuilder();query.codePoints().filter(c->Character.UnicodeScript.of(c)==Character.UnicodeScript.HAN).forEach(needle::appendCodePoint);
        if(needle.length()==0||capacity<1||limit<1)return hits;
        String text=preview(chars,0,chars.length),word=needle.toString();int from=0,previous=0,characterIndex=0;
        while(hits.size()<limit){int offset=text.indexOf(word,from);if(offset<0)break;characterIndex+=text.codePointCount(previous,offset);previous=offset;hits.add(new Hit(characterIndex,capacity,chars));from=offset+1;}
        return hits;
    }
}
