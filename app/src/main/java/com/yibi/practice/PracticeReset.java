package com.yibi.practice;

import java.io.File;
import java.io.IOException;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/** Reset targets are strictly limited to ink files; source books never enter this API. */
final class PracticeReset {
    static final int PAGE=0, BOOK=1, ALL=2, FONT=3;
    interface EmptyWriter { void write(File file) throws IOException; }
    static final class Result {
        final Set<File> cleared=new LinkedHashSet<>();
        final Set<File> failed=new LinkedHashSet<>();
    }

    private static File baseFile(File directory,File candidate) {
        if(!directory.equals(candidate.getParentFile()))return null;
        String name=candidate.getName();
        if(name.endsWith(".json.bak")||name.endsWith(".json.new"))
            name=name.substring(0,name.length()-4);
        return name.endsWith(".json")?new File(directory,name):null;
    }

    static Set<File> targets(File directory,int scope,String bookId,File current,
                             Collection<File> pending) {
        return targets(directory,scope,bookId,current,pending,null,false);
    }

    static Set<File> targets(File directory,int scope,String bookId,File current,Collection<File> pending,String fontId,boolean includeLegacy) {
        if(scope<PAGE||scope>FONT)throw new IllegalArgumentException("Unknown reset scope");
        if(scope==FONT&&(fontId==null||fontId.isEmpty()))throw new IllegalArgumentException("Missing font");
        Set<File> candidates=new LinkedHashSet<>();
        File[] files=directory.listFiles();
        if(files!=null)for(File file:files)candidates.add(file);
        candidates.addAll(pending);
        candidates.add(current);
        Set<File> result=new LinkedHashSet<>();
        for(File candidate:candidates) {
            File base=baseFile(directory,candidate);
            if(base==null)continue;
            if(scope==ALL||(scope==BOOK&&base.getName().startsWith(bookId+"_"))
                ||(scope==PAGE&&base.equals(current))
                ||(scope==FONT&&(base.getName().startsWith(bookId+"_font-"+fontId+"_")
                    ||(includeLegacy&&base.getName().startsWith(bookId+"_")&&!base.getName().startsWith(bookId+"_font-")))))result.add(base);
        }
        return result;
    }

    static Result apply(File directory,int scope,String bookId,File current,
                        Collection<File> pending,EmptyWriter writer) {
        return apply(directory,scope,bookId,current,pending,null,false,writer);
    }

    static Result apply(File directory,int scope,String bookId,File current,Collection<File> pending,String fontId,boolean includeLegacy,EmptyWriter writer) {
        Result result=new Result();
        for(File file:targets(directory,scope,bookId,current,pending,fontId,includeLegacy)) {
            try { writer.write(file);result.cleared.add(file); }
            catch(IOException error) { result.failed.add(file); }
        }
        return result;
    }
}
