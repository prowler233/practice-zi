package com.yibi.practice;

import android.app.*;
import android.os.*;
import android.content.*;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.util.AtomicFile;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

public final class MainActivity extends Activity {
    static final int BG=0xfff4f1eb, PAPER=0xfffffdf7, INK=0xff303631, GREEN=0xff386452, MUTED=0xff777d72;
    static final int IMPORT=10, FONT=11, EXPORT=12;
    static final String[] FONT_IDS={"wenkai","tianyingzhang","founder","pangzhonghua","custom","system"};
    static final String[] FONT_NAMES={"霞鹜文楷","田英章硬笔楷书","方正硬笔楷书","庞中华硬笔楷书","自定义字体","系统字体"};
    String selectedFont="wenkai";
    final ArrayList<Book> books=new ArrayList<>();
    final ExecutorService io=Executors.newSingleThreadExecutor();
    final Handler handler=new Handler(Looper.getMainLooper());
    android.content.SharedPreferences prefs;
    Book book; int page=0, cols=6, mode=0, grid=0, opacity=27, color=INK; float width=4;
    boolean penOnly=true, eraser=false, pressure=false, changing=false, resetting=false;
    boolean referenceVisible=true, selectingCell=false, selectingRow=false, full=false; int selectedCell=-1,navigationCell=-1;
    Button exitFull,fullPrev,fullNext;LinearLayout fullNavigation;TextView fullCounter;
    Typeface practiceFont; LinearLayout root, bar, tools, bottom, sidebar, bookList; TextView title, counter, status;
    AlertDialog resetChooser,resetConfirmation,fontChooser,settingsDialog,fontNaming;
    Button prev,next,undo,pen,erase; Spinner modeSpinner,gridSpinner,colsSpinner; CheckBox referenceToggle; Sheet sheet;
    Bitmap source; File inkDir, libraryDir; String fontLabel="系统字体（可导入楷体）"; boolean dirty=false;
    final Runnable deferredSave=()->saveInk();
    // Completed strokes are immutable. The UI keeps pending snapshots so a quick
    // page switch never reloads an older file while the worker is still saving.
    static final class PendingInk {
        final File file;
        final ArrayList<Stroke> strokes;
        boolean failed;
        PendingInk(File file, ArrayList<Stroke> strokes) { this.file=file; this.strokes=strokes; }
    }
    final HashMap<String,PendingInk> pendingInk=new HashMap<>();
    static class Book {
        String id,title,author,kind,text; int pages; boolean custom; int[] chars;
        Book(JSONObject j) throws JSONException {id=j.getString("id");title=j.getString("title");author=j.optString("author");kind=j.getString("kind");text=j.optString("text");pages=j.optInt("pages",1);custom=j.optBoolean("custom");chars=text.codePoints().filter(c->Character.UnicodeScript.of(c)==Character.UnicodeScript.HAN).toArray();}
        JSONObject json() throws JSONException {return new JSONObject().put("id",id).put("title",title).put("author",author).put("kind",kind).put("text",text).put("pages",pages).put("custom",custom);}
    }
    @Override public void onCreate(Bundle state){super.onCreate(state);prefs=getSharedPreferences("practice",MODE_PRIVATE);inkDir=new File(getFilesDir(),"ink");inkDir.mkdirs();libraryDir=new File(getFilesDir(),"books");libraryDir.mkdirs();
        cols=prefs.getInt("cols",6);mode=prefs.getInt("mode",0);grid=prefs.getInt("grid",0);opacity=prefs.getInt("opacity",27);color=prefs.getInt("color",INK);width=prefs.getFloat("width",4);penOnly=prefs.getBoolean("penOnly",true);pressure=prefs.getBoolean("pressure",false);
        loadBooks();migratePracticeSettings();book=books.get(0);for(Book b:books)if(b.id.equals(prefs.getString("book","basic")))book=b;if(hiddenBooks().contains(book.id))book=visibleBooks().get(0);loadBookSettings();page=rememberedPage();buildUI();preferSmoothDisplay();loadPage();setFullScreen(prefs.getBoolean("fullScreen",false));if(state==null)receiveFile(getIntent());}
    int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    static byte[] readAll(InputStream in,int max) throws IOException {try(InputStream src=in;ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=src.read(b))!=-1){if(out.size()+n>max)throw new IOException("文件过大");out.write(b,0,n);}return out.toByteArray();}}
    String readText(File f) throws IOException {return new String(readAll(new FileInputStream(f),40*1024*1024),StandardCharsets.UTF_8);}
    void atomic(File f,byte[] data) throws IOException {AtomicFile af=new AtomicFile(f);FileOutputStream os=af.startWrite();try{os.write(data);af.finishWrite(os);}catch(IOException e){af.failWrite(os);throw e;}}
    File fontFile(String id) {
        return id.equals("custom")?new File(getFilesDir(),"custom-font.ttf")
            :new File(new File(getFilesDir(),"fonts"),id+".ttf");
    }
    Typeface readFont(File file) throws IOException {
        FontFile.validate(file);
        Typeface loaded=new Typeface.Builder(file).build();
        if(loaded==null)throw new IOException("文件不是有效的 TTF/OTF 字体");
        return loaded;
    }
    boolean knownFontId(String id){return Arrays.asList(FONT_IDS).contains(id)||id.matches("import_[0-9a-f-]{36}");}
    JSONArray importedFonts(){
        try{return new JSONArray(prefs.getString("importedFonts","[]"));}
        catch(JSONException error){throw new IllegalStateException("字体列表无法读取，原记录仍保留",error);}
    }
    LinkedHashMap<String,String> fontOptions(){
        LinkedHashMap<String,String> options=new LinkedHashMap<>();options.put("wenkai",FONT_NAMES[0]);options.put("system","系统字体");
        // Keep previously imported slot files and their book selections intact.
        for(int i=1;i<=4;i++)if(fontFile(FONT_IDS[i]).isFile())options.put(FONT_IDS[i],prefs.getString("importedFontName_"+FONT_IDS[i],FONT_NAMES[i]));
        JSONArray fonts=importedFonts();
        for(int i=0;i<fonts.length();i++){JSONObject font=fonts.optJSONObject(i);if(font==null)continue;String id=font.optString("id");if(knownFontId(id)&&id.startsWith("import_")&&fontFile(id).isFile())options.put(id,font.optString("name","导入字体"));}
        return options;
    }
    void registerFont(String id,String fileName){
        String name=fileName.replaceFirst("(?i)\\.(ttf|otf)$","").trim();if(name.isEmpty())name="导入字体";
        try{JSONArray fonts=importedFonts();fonts.put(new JSONObject().put("id",id).put("name",name));prefs.edit().putString("importedFonts",fonts.toString()).apply();}
        catch(JSONException error){throw new IllegalStateException(error);}
    }
    void renameFont(String id,String name){
        try{
            JSONArray fonts=importedFonts();
            for(int i=0;i<fonts.length();i++){JSONObject font=fonts.getJSONObject(i);if(id.equals(font.optString("id")))font.put("name",name);}
            prefs.edit().putString("importedFonts",fonts.toString()).putString("importedFontName_"+id,name).apply();
            if(selectedFont.equals(id)){loadFont();sheet.rebuildGuide();refresh();}
        }catch(JSONException error){toast("命名未保存，字体文件仍保留");}
    }
    void nameFont(String id,boolean justImported){
        String current=fontOptions().get(id);if(current==null)return;
        EditText input=new EditText(this);input.setId(android.R.id.edit);input.setSingleLine(true);input.setText(current);input.selectAll();input.setHint("字体名称");
        LinearLayout panel=new LinearLayout(this);panel.setPadding(dp(20),dp(8),dp(20),dp(8));panel.addView(input,new LinearLayout.LayoutParams(-1,-2));
        fontNaming=new AlertDialog.Builder(this).setTitle(justImported?"字体已导入，请命名":"重命名字体").setView(panel)
            .setPositiveButton("保存",(d,w)->{String name=input.getText().toString().trim();renameFont(id,name.isEmpty()?current:name);})
            .setNegativeButton("保留原名",null).show();
    }
    void loadFont() {
        selectedFont=prefs.getString(bookKey("font"),prefs.getString("practiceFontId",fontFile("custom").isFile()?"custom":"wenkai"));
        if(!knownFontId(selectedFont))selectedFont="wenkai";
        try {
            if(selectedFont.equals("system"))practiceFont=Typeface.create("sans-serif",Typeface.NORMAL);
            else if(selectedFont.equals("wenkai"))practiceFont=Typeface.createFromAsset(getAssets(),"practice-font.ttf");
            else practiceFont=readFont(fontFile(selectedFont));
            fontLabel=fontOptions().getOrDefault(selectedFont,"导入字体");
        } catch(Exception error) {
            // Missing named fonts are never silently labelled as that font.
            selectedFont="wenkai";
            try {practiceFont=Typeface.createFromAsset(getAssets(),"practice-font.ttf");fontLabel=FONT_NAMES[0];}
            catch(Exception fallback){selectedFont="system";practiceFont=Typeface.create("sans-serif",Typeface.NORMAL);fontLabel="系统字体";}
            prefs.edit().putString(bookKey("font"),selectedFont).apply();
        }
    }
    void selectFont(String id) {
        if(id.equals(selectedFont))return;
        flush();prefs.edit().putString(bookKey("font"),id).apply();
        loadFont();loadFontSettings();page=rememberedPage();loadPage();
    }
    void importFont(){pick(FONT,new String[]{"*/*"});}
    void showFonts(){
        LinkedHashMap<String,String> options=fontOptions();ArrayList<String> ids=new ArrayList<>(options.keySet());
        String[] names=options.values().toArray(new String[0]);
        fontChooser=new AlertDialog.Builder(this).setTitle("字体")
            .setSingleChoiceItems(names,ids.indexOf(selectedFont),(dialog,index)->{dialog.dismiss();selectFont(ids.get(index));})
            .setNeutralButton("导入字体",(dialog,which)->importFont()).setNegativeButton("关闭",null).show();
        fontChooser.getListView().setOnItemLongClickListener((list,view,index,rowId)->{
            String id=ids.get(index);if(id.equals("wenkai")||id.equals("system"))return false;
            fontChooser.dismiss();nameFont(id,false);return true;
        });
    }
    void loadBooks(){try{JSONArray a=new JSONArray(new String(readAll(getAssets().open("books.json"),2*1024*1024),StandardCharsets.UTF_8));for(int i=0;i<a.length();i++){Book item=new Book(a.getJSONObject(i));if(!deletedBuiltins().contains(item.id))books.add(item);}File f=new File(libraryDir,"catalog.json");if(f.exists()){a=new JSONArray(readText(f));for(int i=0;i<a.length();i++)books.add(new Book(a.getJSONObject(i)));}}catch(Exception e){toast("字帖库读取失败："+e.getMessage());}if(books.isEmpty())try{books.add(new Book(new JSONObject().put("id","empty").put("title","空白练习纸").put("kind","blank")));}catch(Exception ignored){}}
    void persistBooks() throws Exception {JSONArray a=new JSONArray();for(Book b:books)if(b.custom)a.put(b.json());atomic(new File(libraryDir,"catalog.json"),a.toString().getBytes(StandardCharsets.UTF_8));}
    int capacity(){return cols*cols/(mode==1?2:1);} int total(){return book.kind.equals("blank")?100:book.kind.equals("text")?Math.max(1,(book.chars.length+capacity()-1)/capacity()):Math.max(1,book.pages);}
    String legacyPagePrefix(){return PracticePages.legacyPrefix(book.id,book.kind,mode,cols);}
    String pagePrefix(){return PracticePages.prefix(book.id,selectedFont,book.kind,mode,cols);}
    File pageFile(){return new File(inkDir,pagePrefix()+"_"+page+".json");}
    String bookKey(String setting){return "book_"+book.id+"_"+setting;}
    String practiceKey(String setting){return "practice_"+book.id+"_"+selectedFont+"_"+setting;}
    String legacyOwner(){return prefs.getString("legacyInkFont_"+book.id,"");}
    void migratePracticeSettings(){
        android.content.SharedPreferences.Editor editor=prefs.edit();
        for(Book item:books){
            String ownerKey="legacyInkFont_"+item.id;
            String owner=prefs.getString(ownerKey,prefs.getString("book_"+item.id+"_font",prefs.getString("practiceFontId",fontFile("custom").isFile()?"custom":"wenkai")));
            if(!prefs.contains(ownerKey))editor.putString(ownerKey,owner);
            String prefix="practice_"+item.id+"_"+owner+"_";
            if(prefs.contains(prefix+"mode"))continue;
            for(String key:new String[]{"cols","mode","grid","opacity"}){
                int fallback=key.equals("cols")?6:key.equals("opacity")?27:0;
                editor.putInt(prefix+key,prefs.getInt("book_"+item.id+"_"+key,prefs.getInt(key,fallback)));
            }
            editor.putBoolean(prefix+"referenceVisible",prefs.getBoolean("book_"+item.id+"_referenceVisible",prefs.getInt("book_"+item.id+"_mode",prefs.getInt("mode",0))!=2));
            editor.putFloat(prefix+"width",prefs.getFloat("width",4));
        }
        editor.apply();
    }
    int rememberedPage(){int fallback=selectedFont.equals(legacyOwner())?prefs.getInt("page_"+legacyPagePrefix(),0):0;return Math.max(0,Math.min(total()-1,prefs.getInt("page_"+pagePrefix(),fallback)));}
    void loadFontSettings(){
        cols=prefs.getInt(practiceKey("cols"),6);mode=prefs.getInt(practiceKey("mode"),0);grid=prefs.getInt(practiceKey("grid"),0);opacity=prefs.getInt(practiceKey("opacity"),27);
        width=prefs.getFloat(practiceKey("width"),4);referenceVisible=prefs.getBoolean(practiceKey("referenceVisible"),mode!=2);
    }
    void loadBookSettings(){loadFont();loadFontSettings();}
    void savePrefs(){
        prefs.edit().putString("book",book.id).putInt("page_"+pagePrefix(),page)
            .putInt(practiceKey("cols"),cols).putInt(practiceKey("mode"),mode)
            .putInt(practiceKey("grid"),grid).putInt(practiceKey("opacity"),opacity)
            .putString(bookKey("font"),selectedFont).putBoolean(practiceKey("referenceVisible"),referenceVisible)
            .putInt("color",color).putFloat(practiceKey("width"),width)
            .putBoolean("penOnly",penOnly).putBoolean("pressure",pressure).apply();
    }
    void markDirty(){dirty=true;handler.removeCallbacks(deferredSave);handler.postDelayed(deferredSave,350);updateButtons();}
    void enqueueInk(PendingInk snapshot) {
        snapshot.failed=false;
        io.execute(()->{
            try {
                JSONArray data=new JSONArray();
                for(Stroke stroke:snapshot.strokes) data.put(stroke.json());
                // Empty arrays are durable reset markers; stale backup files
                // must never make a reset page reappear.
                atomic(snapshot.file,data.toString().getBytes(StandardCharsets.UTF_8));
                handler.post(()->pendingInk.remove(snapshot.file.getPath(),snapshot));
            } catch(Exception error) {
                handler.post(()->{
                    if(pendingInk.get(snapshot.file.getPath())!=snapshot)return;
                    snapshot.failed=true;
                    if(!resetting&&pageFile().equals(snapshot.file))dirty=true;
                    if(!isDestroyed())toast("笔迹保存失败，记录暂留内存，请导出备份");
                });
            }
        });
    }
    void saveInk() {
        handler.removeCallbacks(deferredSave);
        if(resetting||!dirty||sheet==null)return;
        PendingInk snapshot=new PendingInk(pageFile(),new ArrayList<>(sheet.strokes));
        pendingInk.put(snapshot.file.getPath(),snapshot);
        dirty=false;
        enqueueInk(snapshot);
    }
    void flush() {
        if(!resetting) {
            if(sheet!=null)sheet.finishStroke();
            saveInk();
            for(PendingInk snapshot:new ArrayList<>(pendingInk.values()))
                if(snapshot.failed)enqueueInk(snapshot);
        }
        savePrefs();
    }
    void showReset() {
        if(selectingCell){selectingCell=false;selectingRow=false;selectedCell=-1;sheet.invalidate();refresh();return;}
        sheet.finishStroke();
        saveInk();
        resetChooser=new AlertDialog.Builder(this).setTitle("重新练习 · 选择重置范围")
            .setItems(new String[]{"选择一格重写","选择一行重写","当前页","本字帖的某个字体","本字帖全部字体","所有字帖"},(dialog,scope)->{switch(scope){case 0:beginCellReset();break;case 1:beginRegionReset(true);break;case 2:confirmReset(PracticeReset.PAGE);break;case 3:chooseResetFont();break;case 4:confirmReset(PracticeReset.BOOK);break;case 5:confirmReset(PracticeReset.ALL);break;}})
            .setNegativeButton("取消",null).show();
    }
    void beginCellReset(){beginRegionReset(false);}
    void beginRegionReset(boolean row){
        if(!book.kind.equals("text")&&!book.kind.equals("blank")){toast("单格重写适用于文字字帖和空白练习纸");return;}
        sheet.finishStroke();selectingCell=true;selectingRow=row;selectedCell=-1;navigationCell=-1;
        refresh();sheet.invalidate();toast(row?"请点选要重写的一行；再点重置可取消":"请点选要重写的一格；再点重置可取消");
    }
    void confirmCellReset(int cellIndex){
        selectedCell=cellIndex;sheet.invalidate();
        final File target=pageFile();final int targetCols=cols;final boolean row=selectingRow;
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(row?"重写这一行？":"重写这一格？")
            .setMessage("清除「"+book.title+"」字体「"+fontLabel+"」第 "+(page+1)+" 页，第 "+(cellIndex/cols+1)+" 行"+(row?"的笔迹。其他行会保留。":"、第 "+(cellIndex%cols+1)+" 列的笔迹。其他格子会保留。"))
            .setNegativeButton("取消",null).setPositiveButton("确认重置",(d,w)->{
                if(!pageFile().equals(target)||cols!=targetCols)return;
                sheet.finishStroke();
                float cell=(Sheet.N-56f)/cols,x=row?28:28+(cellIndex%cols)*cell,y=28+(cellIndex/cols)*cell;
                Stroke clear=new Stroke(0,0,true);clear.clearRect=new float[]{x,y,row?Sheet.N-28:x+cell,y+cell};
                sheet.strokes.add(clear);sheet.rebuildInk();markDirty();saveInk();
                toast(row?"这一行已重置，可以重新练习":"这一格已重置，可以重新练习");
            }).create();
        resetConfirmation=dialog;
        dialog.setOnDismissListener(d->{selectingCell=false;selectingRow=false;selectedCell=-1;sheet.invalidate();refresh();});
        dialog.show();Button confirm=dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        confirm.setEnabled(false);confirm.setTextColor(0xffae473e);
        handler.postDelayed(()->{if(dialog.isShowing())confirm.setEnabled(true);},700);
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).requestFocus();
    }
    void toggleReference(){sheet.finishStroke();referenceVisible=!referenceVisible;sheet.rebuildGuide();savePrefs();updateButtons();}
    void chooseResetFont(){
        LinkedHashMap<String,String> options=fontOptions();ArrayList<String> ids=new ArrayList<>(options.keySet());
        new AlertDialog.Builder(this).setTitle("选择要重置笔迹的字体")
            .setItems(options.values().toArray(new String[0]),(d,i)->confirmReset(PracticeReset.FONT,ids.get(i),options.get(ids.get(i)))).setNegativeButton("取消",null).show();
    }
    void confirmReset(int scope){confirmReset(scope,selectedFont,fontLabel);}
    void confirmReset(int scope,String resetFont,String resetLabel) {
        final String[] titles={"重置当前页？","重置当前字帖？","重置全部练习笔迹？","重置本字帖的这个字体？"};
        String detail=scope==PracticeReset.FONT?"仅清除「"+book.title+"」字体「"+resetLabel+"」所有页面、练习模式和格数下的笔迹。其他字体会保留。":scope==PracticeReset.PAGE
            ?"将清除「"+book.title+"」当前字体「"+fontLabel+"」、模式、格数下第 "+(page+1)+" 页的笔迹。"
            :scope==PracticeReset.BOOK
            ?"将清除「"+book.title+"」所有字体、所有页面、所有练习模式和格数下的笔迹。"
            :"将清除所有字帖、所有字体、所有页面、所有练习模式和格数下的笔迹。";
        AlertDialog confirmation=new AlertDialog.Builder(this).setTitle(titles[scope])
            .setMessage(detail+"\n\n字帖、导入文件、字体和设置会保留。重置后可再次书写，此操作不可撤销。")
            .setNegativeButton("取消",null).setPositiveButton("确认重置",(dialog,which)->resetPractice(scope,resetFont)).create();
        resetConfirmation=confirmation;
        confirmation.show();
        Button confirm=confirmation.getButton(AlertDialog.BUTTON_POSITIVE);
        confirm.setTextColor(0xffae473e);
        confirm.setEnabled(false);
        // Disable immediately, before another input event can be dispatched.
        handler.postDelayed(()->{if(confirmation.isShowing())confirm.setEnabled(true);},700);
        confirmation.getButton(AlertDialog.BUTTON_NEGATIVE).requestFocus();
    }
    void resetPractice(int scope){resetPractice(scope,selectedFont);}
    void resetPractice(int scope,String resetFont) {
        if(resetting)return;
        flush();
        final File current=pageFile();
        final String bookId=book.id;final boolean includeLegacy=resetFont.equals(legacyOwner());
        final ArrayList<File> pendingFiles=new ArrayList<>();
        for(PendingInk snapshot:pendingInk.values())pendingFiles.add(snapshot.file);
        resetting=true;
        ProgressDialog progress=ProgressDialog.show(this,"重新练习","正在重置笔迹…",true,false);
        io.execute(()->{
            PracticeReset.Result result=PracticeReset.apply(inkDir,scope,bookId,current,pendingFiles,resetFont,includeLegacy,
                file->atomic(file,"[]".getBytes(StandardCharsets.UTF_8)));
            handler.post(()->{
                for(File file:result.cleared)pendingInk.remove(file.getPath());
                resetting=false;
                if(isDestroyed())return;
                progress.dismiss();
                if(result.cleared.contains(current)) {
                    dirty=false;
                    sheet.strokes.clear();sheet.active=null;sheet.pointer=-1;
                    sheet.rebuildInk();
                }
                if(result.failed.isEmpty()&&(scope==PracticeReset.BOOK||scope==PracticeReset.ALL||scope==PracticeReset.FONT&&selectedFont.equals(resetFont))){page=0;loadPage();}
                else {updateButtons();savePrefs();}
                toast(result.failed.isEmpty()?"笔迹已重置，可以重新练习":"部分笔迹未能重置，请重试；字帖文件未删除");
            });
        });
    }
    void switchBook(Book b){flush();migratePracticeSettings();book=b;loadBookSettings();page=rememberedPage();loadPage();}
    void move(int n){if(n<0||n>=total()||n==page)return;flush();page=n;loadPage();}
    void changeLayout(int newMode,int newCols){if(mode==newMode&&cols==newCols)return;flush();if(mode!=newMode)referenceVisible=newMode!=2;mode=newMode;cols=newCols;page=rememberedPage();loadPage();}
    void loadPage(){selectingCell=false;selectingRow=false;selectedCell=-1;navigationCell=-1;dirty=false;if(source!=null){source.recycle();source=null;}try{if(book.kind.equals("pdf")){try(ParcelFileDescriptor fd=ParcelFileDescriptor.open(new File(libraryDir,book.id+".data"),ParcelFileDescriptor.MODE_READ_ONLY);PdfRenderer renderer=new PdfRenderer(fd);PdfRenderer.Page p=renderer.openPage(page)){int w=p.getWidth(),h=p.getHeight();float k=1400f/Math.max(w,h);source=Bitmap.createBitmap(Math.max(1,Math.round(w*k)),Math.max(1,Math.round(h*k)),Bitmap.Config.ARGB_8888);source.eraseColor(Color.WHITE);p.render(source,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);}}else if(book.kind.equals("image"))source=decodeImage(new File(libraryDir,book.id+".data"));}catch(Exception e){toast("字帖页面无法打开："+e.getMessage());}
        sheet.strokes.clear();sheet.active=null;sheet.pointer=-1;sheet.resetZoom();try{File f=pageFile();PendingInk queued=pendingInk.get(f.getPath());if(queued!=null){sheet.strokes.addAll(queued.strokes);}else {File legacy=new File(inkDir,legacyPagePrefix()+"_"+page+".json");f=PracticePages.source(f,legacy,selectedFont,legacyOwner());if(PracticePages.saved(f)){JSONArray a=new JSONArray(new String(readAll(new AtomicFile(f).openRead(),40*1024*1024),StandardCharsets.UTF_8));for(int i=0;i<a.length();i++)sheet.strokes.add(new Stroke(a.getJSONObject(i)));}}}catch(Exception e){toast("笔迹读取失败，原文件仍保留");}
        sheet.rebuildGuide();sheet.rebuildInk();refresh();savePrefs();}
    Bitmap decodeImage(File f){BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeFile(f.toString(),o);if(o.outWidth<=0||o.outHeight<=0)return null;o.inSampleSize=1;while(Math.max(o.outWidth,o.outHeight)/o.inSampleSize>1800)o.inSampleSize*=2;o.inJustDecodeBounds=false;return BitmapFactory.decodeFile(f.toString(),o);}
    TextView label(String s,int size,int c){TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(c);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
    LinearLayout horizontal(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    Button button(String s,Runnable r){Button b=new Button(this);b.setText(s);b.setTextSize(13);b.setAllCaps(false);b.setTextColor(GREEN);b.setMinWidth(dp(48));b.setMinimumWidth(dp(48));b.setMinHeight(dp(44));b.setPadding(dp(10),0,dp(10),0);b.setOnClickListener(v->r.run());return b;}
    void add(LinearLayout l,View v){l.addView(v,new LinearLayout.LayoutParams(-2,-2));}
    void weighted(LinearLayout l,View v){l.addView(v,new LinearLayout.LayoutParams(0,-2,1));}
    Spinner spin(String[] options,int selected,java.util.function.IntConsumer cb){Spinner sp=new Spinner(this);ArrayAdapter<String> a=new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,options);sp.setAdapter(a);sp.setSelection(selected,false);sp.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(AdapterView<?> p){}public void onItemSelected(AdapterView<?> p,View v,int i,long id){if(!changing&&sheet!=null)cb.accept(i);}});return sp;}
    void buildUI(){root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(BG);root.setPadding(dp(8),dp(4),dp(8),dp(4));setContentView(root);
        bar=horizontal();add(bar,button("我的字帖",this::showLibrary));title=label("一笔",20,GREEN);title.setMaxLines(1);title.setEllipsize(android.text.TextUtils.TruncateAt.END);weighted(bar,title);add(bar,button("设置",this::showSettings));add(bar,button("全屏",()->setFullScreen(true)));root.addView(bar,new LinearLayout.LayoutParams(-1,-2));
        tools=new LinearLayout(this);tools.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row=horizontal();row.setGravity(Gravity.CENTER);
        pen=button("笔 ✓",()->{eraser=false;updateButtons();});erase=button("橡皮",()->{eraser=true;updateButtons();});
        add(row,pen);add(row,erase);
        undo=button("撤销",()->{sheet.finishStroke();if(!sheet.strokes.isEmpty()){sheet.strokes.remove(sheet.strokes.size()-1);sheet.rebuildInk();markDirty();}});
        add(row,undo);add(row,button("重置",this::showReset));
        tools.addView(scrollRow(row));root.addView(tools,new LinearLayout.LayoutParams(-1,-2));
        sheet=new Sheet();FrameLayout canvasArea=new FrameLayout(this);canvasArea.addView(sheet,new FrameLayout.LayoutParams(-1,-1));
        exitFull=button("退出全屏",()->setFullScreen(false));FrameLayout.LayoutParams exitParams=new FrameLayout.LayoutParams(-2,dp(44),Gravity.TOP|Gravity.END);canvasArea.addView(exitFull,exitParams);exitFull.setVisibility(View.GONE);
        fullNavigation=horizontal();fullNavigation.setGravity(Gravity.CENTER);fullNavigation.setBackgroundColor(PAPER);
        fullPrev=button("‹ 上一页",()->move(page-1));fullNext=button("下一页 ›",()->move(page+1));
        fullCounter=label("",13,INK);fullCounter.setGravity(Gravity.CENTER);fullCounter.setMinWidth(dp(88));fullCounter.setOnClickListener(v->showNavigation());
        add(fullNavigation,fullPrev);add(fullNavigation,fullCounter);add(fullNavigation,fullNext);
        FrameLayout.LayoutParams navigationParams=new FrameLayout.LayoutParams(-2,dp(44),Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);canvasArea.addView(fullNavigation,navigationParams);fullNavigation.setVisibility(View.GONE);
        for(View control:new View[]{fullPrev,fullNext,fullCounter,exitFull})control.setOnTouchListener((v,event)->sheet.pointer!=-1);
        root.addView(canvasArea,new LinearLayout.LayoutParams(-1,0,1));
        bottom=horizontal();prev=button("‹ 上一页",()->move(page-1));next=button("下一页 ›",()->move(page+1));add(bottom,prev);counter=label("1 / 1",15,INK);counter.setGravity(Gravity.CENTER);weighted(bottom,counter);counter.setOnClickListener(v->showNavigation());add(bottom,next);root.addView(bottom,new LinearLayout.LayoutParams(-1,-2));status=label("",12,MUTED);status.setGravity(Gravity.CENTER);}
    HorizontalScrollView scrollRow(LinearLayout row){HorizontalScrollView h=new HorizontalScrollView(this);h.setHorizontalScrollBarEnabled(false);h.addView(row);return h;}
    void refresh(){changing=true;title.setText("一笔 · "+book.title);counter.setText((page+1)+" / "+total()+" · 目录/查找");prev.setEnabled(page>0);next.setEnabled(page+1<total());fullPrev.setEnabled(page>0);fullNext.setEnabled(page+1<total());fullCounter.setText((page+1)+" / "+total()+" ▾");
        if(modeSpinner!=null){modeSpinner.setSelection(mode);colsSpinner.setSelection((cols-4)/2);gridSpinner.setSelection(grid);modeSpinner.setEnabled(book.kind.equals("text"));colsSpinner.setEnabled(book.kind.equals("text")||book.kind.equals("blank"));gridSpinner.setEnabled(book.kind.equals("text")||book.kind.equals("blank"));}
        changing=false;if(referenceToggle!=null)referenceToggle.setChecked(referenceVisible);status.setText(selectingCell?"点选一格重写 · 再点重置取消":(penOnly?"S Pen 模式 · 手指翻页/缩放":"手指与笔均可书写")+" · "+fontLabel+" · 本地自动保存");updateButtons();}
    void updateButtons(){if(sheet==null||undo==null)return;undo.setEnabled(!sheet.strokes.isEmpty());pen.setText(eraser?"笔":"笔 ✓");erase.setText(eraser?"橡皮 ✓":"橡皮");}
    void setFullScreen(boolean enabled){
        sheet.finishStroke();full=enabled;bar.setVisibility(full?View.GONE:View.VISIBLE);tools.setVisibility(full?View.GONE:View.VISIBLE);bottom.setVisibility(full?View.GONE:View.VISIBLE);exitFull.setVisibility(full?View.VISIBLE:View.GONE);fullNavigation.setVisibility(full?View.VISIBLE:View.GONE);
        FrameLayout.LayoutParams canvasParams=(FrameLayout.LayoutParams)sheet.getLayoutParams();canvasParams.bottomMargin=full?dp(48):0;sheet.setLayoutParams(canvasParams);applyFullScreen();prefs.edit().putBoolean("fullScreen",full).apply();
    }
    void preferSmoothDisplay(){
        Display display=getWindowManager().getDefaultDisplay();Display.Mode current=display.getMode();float refresh=current.getRefreshRate();
        for(Display.Mode mode:display.getSupportedModes())if(mode.getPhysicalWidth()==current.getPhysicalWidth()&&mode.getPhysicalHeight()==current.getPhysicalHeight())refresh=Math.max(refresh,mode.getRefreshRate());
        WindowManager.LayoutParams attributes=getWindow().getAttributes();attributes.preferredRefreshRate=refresh;getWindow().setAttributes(attributes);
    }
    void applyFullScreen(){getWindow().getDecorView().setSystemUiVisibility(full?View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_LAYOUT_STABLE|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);}
    @Override public void onWindowFocusChanged(boolean focused){super.onWindowFocusChanged(focused);if(focused&&full)applyFullScreen();}
    @Override public void onBackPressed(){if(full)setFullScreen(false);else super.onBackPressed();}
    void showNavigation(){sheet.finishStroke();saveInk();new AlertDialog.Builder(this).setTitle("定位 · "+book.title).setItems(new String[]{"页码目录","关键词定位","输入页码"},(d,i)->{if(i==0)showDirectory();else if(i==1)searchText();else jump();}).setNegativeButton("关闭",null).show();}
    void showDirectory(){
        android.widget.BaseAdapter adapter=new android.widget.BaseAdapter(){
            public int getCount(){return total();}public Object getItem(int i){return i;}public long getItemId(int i){return i;}
            public View getView(int i,View old,android.view.ViewGroup parent){TextView row=old instanceof TextView?(TextView)old:label("",16,INK);row.setPadding(dp(20),dp(12),dp(16),dp(12));row.setText("第 "+(i+1)+" 页"+(i==page?" ✓":"")+(book.kind.equals("text")?" · "+PracticePages.preview(book.chars,i*capacity(),i*capacity()+14):""));return row;}
        };
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("页码目录").setAdapter(adapter,(d,i)->move(i)).setNegativeButton("关闭",null).show();dialog.getListView().setSelection(page);
    }
    void searchText(){
        if(!book.kind.equals("text")){toast("关键词定位支持文字字帖；PDF 和图片可用页码目录");return;}
        EditText input=new EditText(this);input.setSingleLine(true);input.setHint("输入要练的字或句子");
        new AlertDialog.Builder(this).setTitle("关键词定位").setView(input).setNegativeButton("取消",null).setPositiveButton("查找",(d,w)->findText(input.getText().toString())).show();
    }
    void findText(String query){
        if(query.codePoints().noneMatch(c->Character.UnicodeScript.of(c)==Character.UnicodeScript.HAN)){toast("请输入要查找的汉字");return;}
        final Book searched=book;final int perPage=capacity();final String searchedFont=selectedFont;
        ProgressDialog progress=ProgressDialog.show(this,"查找","正在定位…",true,false);
        io.execute(()->{List<PracticePages.Hit> hits=PracticePages.find(searched.chars,query,perPage,201);handler.post(()->{
            if(isDestroyed())return;progress.dismiss();
            if(book!=searched||capacity()!=perPage||!selectedFont.equals(searchedFont)){toast("练习设置已变化，请重新查找");return;}
            if(hits.isEmpty()){toast("没有找到相应文字");return;}
            int count=Math.min(200,hits.size());String[] labels=new String[count];for(int i=0;i<count;i++)labels[i]="第 "+(hits.get(i).page+1)+" 页 · "+hits.get(i).context;
            new AlertDialog.Builder(this).setTitle(hits.size()>200?"前 200 处结果，请缩小关键词":"找到 "+count+" 处")
                .setItems(labels,(d,i)->{PracticePages.Hit hit=hits.get(i);move(hit.page);navigationCell=(hit.index%capacity())*(mode==1?2:1);sheet.invalidate();}).setNegativeButton("关闭",null).show();
        });});
    }
    Set<String> hiddenBooks(){return new HashSet<>(prefs.getStringSet("hiddenBooks",Collections.emptySet()));}
    ArrayList<Book> visibleBooks(){
        Set<String> hidden=hiddenBooks();ArrayList<Book> visible=new ArrayList<>();for(Book item:books)if(!hidden.contains(item.id))visible.add(item);
        if(visible.isEmpty()&&!books.isEmpty()){Book fallback=books.get(0);hidden.remove(fallback.id);prefs.edit().putStringSet("hiddenBooks",hidden).apply();visible.add(fallback);}
        return visible;
    }
    void showLibrary(){
        final ArrayList<Book> visible=visibleBooks();String[] names=new String[visible.size()];int selected=visible.indexOf(book);
        for(int i=0;i<names.length;i++){Book b=visible.get(i);names[i]=b.title+(b.custom?" · 自定义":"")+(b.author.isEmpty()?"":"\n"+b.author);}
        LinearLayout actions=horizontal();
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("我的字帖")
            .setSingleChoiceItems(names,selected,(d,i)->{d.dismiss();switchBook(visible.get(i));})
            .setView(actions).setNegativeButton("关闭",null).setNeutralButton("管理字帖",(d,w)->manage()).create();
        weighted(actions,button("导入",()->{dialog.dismiss();showImport();}));weighted(actions,button("导出本页",()->{dialog.dismiss();exportPage();}));dialog.show();
    }
    void manage(){
        final ArrayList<Book> items=new ArrayList<>(books);Set<String> hidden=hiddenBooks();String[] names=new String[items.size()];
        for(int i=0;i<names.length;i++){Book item=items.get(i);names[i]=item.title+(item.custom?" · 自定义":" · 内置")+(hidden.contains(item.id)?" · 已隐藏":"");}
        new AlertDialog.Builder(this).setTitle("管理全部字帖").setItems(names,(d,i)->manageBook(items.get(i))).setNegativeButton("关闭",null).show();
    }
    void manageBook(Book item){
        boolean hidden=hiddenBooks().contains(item.id);String visibility=hidden?"恢复显示":"隐藏";
        String[] actions=item.custom?new String[]{"重命名",visibility,"删除"}:new String[]{visibility,"删除"};
        new AlertDialog.Builder(this).setTitle(item.title).setItems(actions,(d,i)->{
            if(item.custom&&i==0)renameBook(item);else if(item.custom&&i==2||!item.custom&&i==1)confirmDeleteBook(item);else setBookHidden(item,!hidden);
        }).setNegativeButton("取消",null).show();
    }
    void setBookHidden(Book item,boolean hide){
        if(hide&&visibleBooks().size()==1&&!hiddenBooks().contains(item.id)){toast("至少保留一本可见字帖");return;}
        flush();Set<String> hidden=hiddenBooks();if(hide)hidden.add(item.id);else hidden.remove(item.id);prefs.edit().putStringSet("hiddenBooks",hidden).apply();
        if(hide&&book==item)switchBook(visibleBooks().get(0));
        toast(hide?"已隐藏，字帖和笔迹仍保留，可在管理中恢复":"已恢复显示");
    }
    void renameBook(Book item){
        if(!item.custom)return;EditText input=new EditText(this);input.setSingleLine(true);input.setText(item.title);input.selectAll();
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("重命名字帖").setView(input).setNegativeButton("取消",null).setPositiveButton("保存",null).create();dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String name=input.getText().toString().trim();if(name.isEmpty()){input.setError("请输入名称");return;}
            String original=item.title;item.title=name;try{persistBooks();refresh();dialog.dismiss();}catch(Exception error){item.title=original;toast("名称未保存，请重试");}
        });
    }
    void confirmDeleteBook(Book item){
        if(item.id.equals("empty")&&!item.custom){toast("这是没有字帖时的空白练习页");return;}
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("删除「"+item.title+"」？")
            .setMessage("将删除这本字帖及其所有字体下的笔迹，不可撤销。后续更新不会自动恢复。导入的字体文件和其他字帖会保留。")
            .setNegativeButton("取消",null).setPositiveButton("确认删除",(d,w)->deleteBook(item)).create();dialog.show();
        Button confirm=dialog.getButton(AlertDialog.BUTTON_POSITIVE);confirm.setEnabled(false);confirm.setTextColor(0xffae473e);
        handler.postDelayed(()->{if(dialog.isShowing())confirm.setEnabled(true);},700);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).requestFocus();
    }
    Set<String> deletedBuiltins(){return new HashSet<>(prefs.getStringSet("deletedBuiltins",Collections.emptySet()));}
    void deleteBook(Book item){
        if(!books.contains(item)||item.id.equals("empty")&&!item.custom)return;flush();int position=books.indexOf(item);books.remove(item);
        boolean fallback=books.isEmpty();
        if(fallback)try{books.add(new Book(new JSONObject().put("id","empty").put("title","空白练习页").put("kind","blank")));}catch(JSONException error){books.add(item);return;}
        Set<String> previous=deletedBuiltins();
        try{
            if(item.custom)persistBooks();
            else {Set<String> deleted=new HashSet<>(previous);deleted.add(item.id);if(!prefs.edit().putStringSet("deletedBuiltins",deleted).commit())throw new IOException("删除记录未保存");}
        }catch(Exception error){if(fallback)books.clear();books.add(position,item);prefs.edit().putStringSet("deletedBuiltins",previous).apply();toast("删除失败，字帖仍保留");return;}
        Set<String> hidden=hiddenBooks();hidden.remove(item.id);prefs.edit().putStringSet("hiddenBooks",hidden).apply();
        if(book==item){book=visibleBooks().get(0);loadBookSettings();page=rememberedPage();loadPage();}else refresh();
        pendingInk.entrySet().removeIf(entry->entry.getValue().file.getName().startsWith(item.id+"_"));
        io.execute(()->{new File(libraryDir,item.id+".data").delete();File[] files=inkDir.listFiles();if(files!=null)for(File file:files)if(file.getName().startsWith(item.id+"_"))file.delete();});
        toast("字帖已删除");
    }
    void jump(){EditText e=new EditText(this);e.setInputType(2);e.setText(String.valueOf(page+1));new AlertDialog.Builder(this).setTitle("跳转页码（1–"+total()+"）").setView(e).setNegativeButton("取消",null).setPositiveButton("跳转",(d,w)->{try{int p=Integer.parseInt(e.getText().toString());if(p<1||p>total())toast("页码超出范围");else move(p-1);}catch(Exception x){toast("请输入页码");}}).show();}
    void showOpacity(){SeekBar s=new SeekBar(this);s.setMax(100);s.setProgress(opacity);s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){savePrefs();}public void onProgressChanged(SeekBar b,int i,boolean u){opacity=i;sheet.rebuildGuide();}});new AlertDialog.Builder(this).setTitle("范字深浅").setView(s).setPositiveButton("完成",(d,w)->savePrefs()).show();}
    void showPen(){
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(20),dp(8),dp(20),dp(8));
        add(panel,label("笔宽",14,INK));SeekBar slider=new SeekBar(this);slider.setMax(18);slider.setProgress(Math.round(width)-1);panel.addView(slider,new LinearLayout.LayoutParams(-1,-2));
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){savePrefs();}public void onProgressChanged(SeekBar b,int value,boolean user){width=1+value;}});
        CheckBox stylusOnly=new CheckBox(this);stylusOnly.setText("仅 S Pen 书写");stylusOnly.setChecked(penOnly);stylusOnly.setOnCheckedChangeListener((b,on)->{penOnly=on;savePrefs();});panel.addView(stylusOnly);
        CheckBox force=new CheckBox(this);force.setText("压感粗细");force.setChecked(pressure);force.setOnCheckedChangeListener((b,on)->{pressure=on;savePrefs();});panel.addView(force);
        new AlertDialog.Builder(this).setTitle("笔设置").setView(panel).setPositiveButton("完成",(d,w)->savePrefs()).show();
    }
    void showSettings(){
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(20),dp(8),dp(20),dp(12));
        modeSpinner=spin(new String[]{"描红","对照临写","自由写"},mode,i->changeLayout(i,cols));
        colsSpinner=spin(new String[]{"4×4 大格","6×6 中格","8×8 小格"},(cols-4)/2,i->changeLayout(mode,4+i*2));
        gridSpinner=spin(new String[]{"米字格","田字格","方格","无格线"},grid,i->{if(grid!=i){grid=i;sheet.rebuildGuide();savePrefs();}});
        String[] labels={"模式","大小","格线"};Spinner[] controls={modeSpinner,colsSpinner,gridSpinner};
        for(int i=0;i<labels.length;i++){LinearLayout row=horizontal();add(row,label(labels[i],14,INK));weighted(row,controls[i]);panel.addView(row,new LinearLayout.LayoutParams(-1,-2));}
        LinearLayout fonts=horizontal();weighted(fonts,button("字体 · "+fontLabel,()->{settingsDialog.dismiss();showFonts();}));add(fonts,button("导入字体",()->{settingsDialog.dismiss();importFont();}));panel.addView(fonts);
        CheckBox show=new CheckBox(this);referenceToggle=show;show.setText("显示范字");show.setChecked(referenceVisible);show.setEnabled(!book.kind.equals("blank"));show.setOnCheckedChangeListener((b,on)->{if(referenceVisible!=on)toggleReference();});panel.addView(show);
        TextView depth=label("范字深浅 · "+opacity+"%",14,INK);panel.addView(depth);
        SeekBar slider=new SeekBar(this);slider.setMax(100);slider.setProgress(opacity);panel.addView(slider,new LinearLayout.LayoutParams(-1,-2));
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){savePrefs();}public void onProgressChanged(SeekBar b,int value,boolean user){opacity=value;depth.setText("范字深浅 · "+value+"%");sheet.rebuildGuide();}});
        ScrollView scroll=new ScrollView(this);scroll.addView(panel);refresh();
        settingsDialog=new AlertDialog.Builder(this).setTitle("练习设置 · "+book.title).setView(scroll)
            .setPositiveButton("完成",(d,w)->savePrefs()).setNeutralButton("笔设置",(d,w)->showPen()).create();
        settingsDialog.setOnDismissListener(d->{savePrefs();modeSpinner=null;colsSpinner=null;gridSpinner=null;referenceToggle=null;});settingsDialog.show();
    }
    void showLayoutSettings(){showSettings();}
    void showImport(){new AlertDialog.Builder(this).setTitle("导入")
        .setItems(new String[]{"导入字帖 · TXT / PDF / 图片","导入字体 · TTF / OTF","粘贴文字建字帖","从 QQ 聊天文件导入"},(d,i)->{
            if(i==0)pick(IMPORT,new String[]{"*/*"});else if(i==1)importFont();else if(i==2)textDialog();else showQQHelp();
        }).setNegativeButton("取消",null).show();}
    void showQQHelp(){new AlertDialog.Builder(this).setTitle("从 QQ 导入")
        .setMessage("在 QQ 中先下载聊天文件，再点文件的菜单 → 用其他应用打开或分享 → 选择「一笔」。\n\n字体请选择 .ttf 或 .otf 文件；字帖支持 TXT、PDF 和图片。\n\n如果 QQ 的应用列表里没有一笔，请先将文件另存到平板的 Download（下载）目录，再回这里选择文件。压缩包请先解压。")
        .setPositiveButton("选择已保存的文件",(d,w)->pick(IMPORT,new String[]{"*/*"})).setNegativeButton("知道了",null).show();}
    void receiveFile(Intent intent){
        if(intent==null)return;String action=intent.getAction();Uri uri=null;
        if(Intent.ACTION_VIEW.equals(action))uri=intent.getData();
        else if(Intent.ACTION_SEND.equals(action)){
            if(Build.VERSION.SDK_INT>=33)uri=intent.getParcelableExtra(Intent.EXTRA_STREAM,Uri.class);
            else uri=intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if(uri==null&&intent.getClipData()!=null&&intent.getClipData().getItemCount()>0)uri=intent.getClipData().getItemAt(0).getUri();
        }else return;
        if(uri==null){toast("没有收到文件，请在 QQ 中分享已下载的文件");return;}
        if(!"content".equals(uri.getScheme())&&!"file".equals(uri.getScheme())){toast("请分享文件本身，网页链接不能作为字帖或字体导入");return;}
        final Uri received=uri;
        new AlertDialog.Builder(this).setTitle("导入收到的文件？").setMessage(displayName(received))
            .setNegativeButton("取消",null).setPositiveButton("导入",(d,w)->importUri(received,IMPORT)).show();
    }
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);receiveFile(intent);}
    void textDialog(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);l.setPadding(dp(20),dp(8),dp(20),dp(8));EditText n=new EditText(this),t=new EditText(this);n.setHint("字帖名称");t.setHint("粘贴要练习的文字");t.setMinLines(5);t.setGravity(Gravity.TOP);l.addView(n,new LinearLayout.LayoutParams(-1,-2));l.addView(t,new LinearLayout.LayoutParams(-1,-2));new AlertDialog.Builder(this).setTitle("新建文字字帖").setView(l).setNegativeButton("取消",null).setPositiveButton("创建",(d,w)->{try{Book b=newBook(n.getText().toString().trim(),"text",t.getText().toString(),1);if(b.chars.length==0){toast("没有可练习的汉字");return;}register(b);}catch(Exception e){toast("创建失败："+e.getMessage());}}).show();}
    Book newBook(String name,String kind,String text,int pages) throws Exception{return new Book(new JSONObject().put("id",UUID.randomUUID().toString()).put("title",name.isEmpty()?"我的字帖":name).put("kind",kind).put("text",text).put("pages",pages).put("custom",true));}
    void register(Book b) throws Exception{books.add(b);try{persistBooks();}catch(Exception e){books.remove(b);throw e;}switchBook(b);toast("已导入字帖");}
    void pick(int req,String[] mime){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mime.length==1?mime[0]:"*/*");if(mime.length>1)i.putExtra(Intent.EXTRA_MIME_TYPES,mime);try{startActivityForResult(i,req);}catch(Exception e){toast("没有可用的文件选择器");}}
    String displayName(Uri u){
        try(Cursor c=getContentResolver().query(u,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(c!=null&&c.moveToFirst()){String name=c.getString(0);if(name!=null&&!name.trim().isEmpty())return name;}
        }catch(Exception ignored){}
        String name=u.getLastPathSegment();return name==null||name.trim().isEmpty()?"收到的文件":name;
    }
    void copyUri(Uri u,File dest,long limit) throws IOException {try(InputStream in=getContentResolver().openInputStream(u);OutputStream out=new FileOutputStream(dest)){if(in==null)throw new IOException("无法读取文件");byte[] b=new byte[65536];long total=0;int n;while((n=in.read(b))!=-1){total+=n;if(total>limit)throw new IOException("文件超过大小限制");out.write(b,0,n);}}}
    @Override protected void onActivityResult(int req,int result,Intent data){super.onActivityResult(req,result,data);if(result!=RESULT_OK||data==null||data.getData()==null)return;Uri u=data.getData();if(req==EXPORT){writeExport(u);return;}if(req==FONT||req==IMPORT)importUri(u,req);}
    void importUri(Uri u,int req){
        String name=displayName(u),mime="";
        try{String detected=getContentResolver().getType(u);if(detected!=null)mime=detected;}
        catch(Exception ignored){} // Some shared-file providers supply no MIME type.
        final String type=mime;
        final boolean isFont=req==FONT||FontFile.isFontName(name)||FontFile.isFontMime(type);
        final String fontSlot="import_"+UUID.randomUUID();
        ProgressDialog dialog=ProgressDialog.show(this,"导入","正在读取文件…",true,false);
        io.submit(()->{File tmp=null,dest=null;try{tmp=File.createTempFile("import-",".tmp",getCacheDir());copyUri(u,tmp,isFont?64L*1024*1024:150L*1024*1024);
            // Shared files may have an opaque name and application/octet-stream MIME.
            boolean detectedFont=isFont||FontFile.hasFontHeader(tmp);
            if(detectedFont){if(tmp.length()>64L*1024*1024)throw new IOException("字体超过 64 MB 大小限制");readFont(tmp);File f=fontFile(fontSlot);File parent=f.getParentFile();if(parent!=null&&!parent.isDirectory()&&!parent.mkdirs())throw new IOException("无法创建字体目录");atomic(f,readAll(new FileInputStream(tmp),64*1024*1024));runOnUiThread(()->{dialog.dismiss();try{registerFont(fontSlot,name);nameFont(fontSlot,true);}catch(RuntimeException error){toast("字体列表保存失败，原有字体没有改动，请重试");}});return;}
        String low=name.toLowerCase(Locale.ROOT), kind;int pages=1;String text="";if(type.equals("application/pdf")||low.endsWith(".pdf")){kind="pdf";try(ParcelFileDescriptor fd=ParcelFileDescriptor.open(tmp,ParcelFileDescriptor.MODE_READ_ONLY);PdfRenderer pdf=new PdfRenderer(fd)){pages=pdf.getPageCount();if(pages<1)throw new IOException("空 PDF");}}else if(type.startsWith("image/")||low.matches(".*\\.(png|jpe?g|webp|bmp|gif|heic|heif)$")){kind="image";Bitmap test=decodeImage(tmp);if(test==null)throw new IOException("图片格式不受支持");test.recycle();}else if(type.startsWith("text/")||low.endsWith(".txt")){kind="text";byte[] raw=readAll(new FileInputStream(tmp),2*1024*1024);try{text=StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(raw)).toString();}catch(java.nio.charset.CharacterCodingException e){text=new String(raw,java.nio.charset.Charset.forName("GB18030"));}}else {if(low.endsWith(".zip")||low.endsWith(".rar")||low.endsWith(".7z"))throw new IOException("这是压缩包，请先解压，再选择其中的 TTF/OTF 字体或字帖文件");throw new IOException("请选择 TTF/OTF 字体、TXT、PDF 或图片；QQ 文件可先另存到下载目录再导入");}Book b=newBook(name.replaceFirst("\\.[^.]+$",""),kind,text,pages);if(kind.equals("text")&&b.chars.length==0)throw new IOException("文件中没有汉字");if(!kind.equals("text")){dest=new File(libraryDir,b.id+".data");try(InputStream in=new FileInputStream(tmp);OutputStream out=new FileOutputStream(dest)){byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);}}final File committed=dest;runOnUiThread(()->{dialog.dismiss();try{register(b);}catch(Exception e){if(committed!=null)committed.delete();toast("保存失败："+e.getMessage());}});
    }catch(Exception e){if(dest!=null)dest.delete();runOnUiThread(()->{dialog.dismiss();new AlertDialog.Builder(this).setTitle("导入未完成").setMessage((e instanceof SecurityException?"无法读取 QQ 提供的文件。请将文件另存到 Download（下载）目录，然后重新选择。":e.getMessage())+"\n\n现有字帖、字体和笔迹没有删除。") .setPositiveButton("重新选文件",(d,w)->pick(req,new String[]{"*/*"})).setNegativeButton("关闭",null).show();});}finally{if(tmp!=null)tmp.delete();}});}
    Bitmap exportBitmap;
    void exportPage(){sheet.finishStroke();saveInk();if(exportBitmap!=null)exportBitmap.recycle();exportBitmap=sheet.composite();Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/png").putExtra(Intent.EXTRA_TITLE,book.title+"-第"+(page+1)+"页.png");startActivityForResult(i,EXPORT);}
    void writeExport(Uri u){Bitmap b=exportBitmap;exportBitmap=null;if(b==null){toast("请重新导出");return;}io.submit(()->{try(OutputStream os=getContentResolver().openOutputStream(u)){if(os==null||!b.compress(Bitmap.CompressFormat.PNG,100,os))throw new IOException("写入失败");runOnUiThread(()->toast("作品已导出"));}catch(Exception e){runOnUiThread(()->toast("导出失败"));}finally{b.recycle();}});}
    @Override protected void onPause(){flush();if(sheet!=null){sheet.penHovering=false;sheet.penGuardUntil=0;sheet.fingers=false;sheet.multi=false;}super.onPause();}
    @Override public void onConfigurationChanged(Configuration c){super.onConfigurationChanged(c);if(sheet!=null)sheet.resetZoom();}
    @Override protected void onDestroy(){for(AlertDialog dialog:new AlertDialog[]{resetChooser,resetConfirmation,fontChooser,settingsDialog,fontNaming})if(dialog!=null&&dialog.isShowing())dialog.dismiss();handler.removeCallbacks(deferredSave);io.shutdown();if(exportBitmap!=null)exportBitmap.recycle();super.onDestroy();}

    static class Pt {float x,y,p;Pt(float x,float y,float p){this.x=x;this.y=y;this.p=p;}}
    static class Stroke {int color,renderer=1;float width;boolean erase;float[] clearRect;ArrayList<Pt> points=new ArrayList<>();Stroke(int c,float w,boolean e){color=c;width=w;erase=e;}Stroke(JSONObject j)throws JSONException{renderer=j.optInt("v",0);color=j.getInt("c");width=(float)j.getDouble("w");erase=j.getBoolean("e");JSONArray rect=j.optJSONArray("rect");if(rect!=null&&rect.length()==4){clearRect=new float[4];for(int k=0;k<4;k++)clearRect[k]=(float)rect.getDouble(k);}JSONArray a=j.getJSONArray("p");for(int i=0;i<a.length();i++){JSONArray p=a.getJSONArray(i);points.add(new Pt((float)p.getDouble(0),(float)p.getDouble(1),(float)p.getDouble(2)));}}JSONObject json()throws JSONException{JSONArray a=new JSONArray();for(Pt p:points)a.put(new JSONArray().put((double)p.x).put((double)p.y).put((double)p.p));JSONObject j=new JSONObject().put("v",renderer).put("c",color).put("w",(double)width).put("e",erase).put("p",a);if(clearRect!=null){JSONArray rect=new JSONArray();for(float v:clearRect)rect.put((double)v);j.put("rect",rect);}return j;}}
    final class Sheet extends View {
        static final int N=1440;final Bitmap guide=Bitmap.createBitmap(N,N,Bitmap.Config.ARGB_8888),ink=Bitmap.createBitmap(N,N,Bitmap.Config.ARGB_8888);final Canvas g=new Canvas(guide),ic=new Canvas(ink);final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);final ArrayList<Stroke> strokes=new ArrayList<>();Stroke active;int pointer=-1;float zoom=1,panX=0,panY=0,downX,downY,lastX,lastY;boolean fingers=false,multi=false,penHovering=false;long penGuardUntil;final RectF drawingBounds=new RectF();final Path replayPath=new Path();final ArrayList<Path> liveChunks=new ArrayList<>();int liveChunkCount,liveChunkPoints;final float[] quad=new float[8];boolean activeStylus;ScaleGestureDetector scale;
        Sheet(){super(MainActivity.this);setContentDescription("手写练习画布");setFocusable(true);scale=new ScaleGestureDetector(MainActivity.this,new ScaleGestureDetector.SimpleOnScaleGestureListener(){public boolean onScale(ScaleGestureDetector d){float old=zoom;float x=d.getFocusX(),y=d.getFocusY();float nx=localX(x),ny=localY(y);zoom=Math.max(1,Math.min(4,zoom*d.getScaleFactor()));panX=x-(getWidth()-side())/2-nx*side()/N;panY=y-(getHeight()-side())/2-ny*side()/N;clampPan();invalidate();return true;}});}
        float side(){return Math.max(1,Math.min(getWidth(),getHeight())-dp(8))*zoom;}float left(){return (getWidth()-side())/2+panX;}float top(){return(getHeight()-side())/2+panY;}float localX(float x){return(x-left())*N/side();}float localY(float y){return(y-top())*N/side();}float clamp(float f){return Math.max(0,Math.min(N,f));}
        void clampPan(){float maxX=Math.max(0,(side()-Math.min(getWidth(),getHeight())+dp(8))/2);panX=Math.max(-maxX,Math.min(maxX,panX));panY=Math.max(-maxX,Math.min(maxX,panY));}
        void resetZoom(){zoom=1;panX=panY=0;invalidate();}
        void rebuildGuide(){g.drawColor(PAPER);paint.reset();paint.setAntiAlias(true);paint.setFilterBitmap(true);if(book.kind.equals("pdf")||book.kind.equals("image")){if(referenceVisible&&source!=null){float k=Math.min((float)N/source.getWidth(),(float)N/source.getHeight());float w=source.getWidth()*k,h=source.getHeight()*k;paint.setAlpha(Math.round(255*opacity/100f));g.drawBitmap(source,null,new RectF((N-w)/2,(N-h)/2,(N+w)/2,(N+h)/2),paint);paint.setAlpha(255);}invalidate();return;}
            float margin=28,cell=(N-2*margin)/cols;for(int r=0;r<cols;r++)for(int c=0;c<cols;c++){float x=margin+c*cell,y=margin+r*cell;paint.setColor(0xffcda99c);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.7f);if(grid!=3)g.drawRect(x,y,x+cell,y+cell,paint);if(grid==0||grid==1){paint.setColor(0xffddc6bb);paint.setStrokeWidth(1.2f);paint.setPathEffect(new DashPathEffect(new float[]{8,7},0));g.drawLine(x+cell/2,y,x+cell/2,y+cell,paint);g.drawLine(x,y+cell/2,x+cell,y+cell/2,paint);if(grid==0){g.drawLine(x,y,x+cell,y+cell,paint);g.drawLine(x+cell,y,x,y+cell,paint);}paint.setPathEffect(null);}if(book.kind.equals("text")&&referenceVisible&&(mode!=1||c%2==0)){int idx=page*capacity()+(r*cols+c)/(mode==1?2:1);if(idx<book.chars.length){paint.setStyle(Paint.Style.FILL);paint.setColor(INK);paint.setAlpha(mode==1?235:Math.round(255*opacity/100f));paint.setTypeface(practiceFont);paint.setTextSize(cell*.72f);paint.setTextAlign(Paint.Align.CENTER);String ch=new String(Character.toChars(book.chars[idx]));Paint.FontMetrics fm=paint.getFontMetrics();g.drawText(ch,x+cell/2,y+cell/2-(fm.ascent+fm.descent)/2,paint);paint.setAlpha(255);}}}invalidate();}
        void rebuildInk(){ink.eraseColor(Color.TRANSPARENT);for(Stroke stroke:strokes)drawStroke(ic,stroke);if(active!=null&&active.erase)drawStroke(ic,active);invalidate();}
        void drawStroke(Canvas target,Stroke stroke){if(stroke.clearRect!=null){paint.reset();paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));float[] r=stroke.clearRect;target.drawRect(r[0],r[1],r[2],r[3],paint);paint.setXfermode(null);return;}if(stroke.points.isEmpty())return;if(stroke.renderer>=1&&!stroke.erase){replayPath.rewind();Pt previous=null;int chunk=0;for(Pt point:stroke.points){if(chunk==32){drawOutline(target,stroke,replayPath);replayPath.rewind();chunk=0;}appendOutline(replayPath,stroke,previous,point);previous=point;chunk++;}drawOutline(target,stroke,replayPath);return;}segment(target,stroke,null,stroke.points.get(0));for(int i=1;i<stroke.points.size();i++)segment(target,stroke,stroke.points.get(i-1),stroke.points.get(i));}
        void resetLive(){liveChunkCount=0;liveChunkPoints=0;}
        void appendLive(Stroke stroke,Pt previous,Pt point){
            if(liveChunkCount==0||liveChunkPoints==32){
                if(liveChunks.size()==liveChunkCount)liveChunks.add(new Path());
                liveChunks.get(liveChunkCount++).rewind();liveChunkPoints=0;
            }
            appendOutline(liveChunks.get(liveChunkCount-1),stroke,previous,point);liveChunkPoints++;
        }
        void drawLive(Canvas target,Stroke stroke){
            paint.reset();paint.setAntiAlias(true);paint.setStyle(Paint.Style.FILL);paint.setColor(stroke.color);
            for(int i=0;i<liveChunkCount;i++)target.drawPath(liveChunks.get(i),paint);
        }
        void appendOutline(Path path,Stroke stroke,Pt a,Pt b){
            float radius=stroke.width*b.p/2;
            if(a!=null&&PenInput.quad(a.x,a.y,b.x,b.y,stroke.width*a.p/2,radius,quad)){
                path.moveTo(quad[0],quad[1]);path.lineTo(quad[2],quad[3]);path.lineTo(quad[4],quad[5]);path.lineTo(quad[6],quad[7]);path.close();
            }
            path.addCircle(b.x,b.y,radius,Path.Direction.CW);
        }
        void drawOutline(Canvas target,Stroke stroke,Path path){paint.reset();paint.setAntiAlias(true);paint.setStyle(Paint.Style.FILL);paint.setColor(stroke.color);target.drawPath(path,paint);}
        void segment(Canvas target,Stroke stroke,Pt a,Pt b){paint.reset();paint.setAntiAlias(true);paint.setColor(stroke.color);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);if(stroke.erase)paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));float w=stroke.width*(stroke.erase?1:b.p);if(a==null){paint.setStyle(Paint.Style.FILL);target.drawCircle(b.x,b.y,w/2,paint);}else{paint.setStrokeWidth(stroke.width*(stroke.erase?1:(a.p+b.p)/2));target.drawLine(a.x,a.y,b.x,b.y,paint);paint.setStyle(Paint.Style.FILL);target.drawCircle(b.x,b.y,w/2,paint);}paint.setXfermode(null);}
        void addPoint(float x,float y,float p){
            if(active==null)return;
            float nx=localX(x),ny=localY(y);if(!Float.isFinite(nx)||!Float.isFinite(ny))return;
            // Preserve samples outside the paper too. Canvas clipping prevents
            // border streaks that would result from clamping the coordinates.
            Pt b=new Pt(nx,ny,p);
            Pt a=active.points.isEmpty()?null:active.points.get(active.points.size()-1);
            if(a!=null&&a.x==b.x&&a.y==b.y&&a.p==b.p)return;
            active.points.add(b);
            // Preserve actual samples: no trajectory smoothing, beautification,
            // invented taper or prediction points are saved.
            if(active.erase)segment(ic,active,a,b);else appendLive(active,a,b);
            invalidate();
        }
        float pval(float p,boolean stylus){return PenInput.pressure(p,pressure,stylus);}
        boolean stylus(MotionEvent e,int i){int t=e.getToolType(i);return t==MotionEvent.TOOL_TYPE_STYLUS||t==MotionEvent.TOOL_TYPE_ERASER;}
        void start(MotionEvent e,int i){navigationCell=-1;float x=localX(e.getX(i)),y=localY(e.getY(i));if(x<0||x>N||y<0||y>N)return;pointer=e.getPointerId(i);activeStylus=stylus(e,i);resetLive();if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(true);boolean er=eraser||e.getToolType(i)==MotionEvent.TOOL_TYPE_ERASER||(e.getButtonState()&MotionEvent.BUTTON_STYLUS_PRIMARY)!=0;active=new Stroke(color,er?Math.max(24,width*5):width*2,er);if(stylus(e,i)){requestUnbufferedDispatch(e);penGuardUntil=SystemClock.uptimeMillis()+200;}addPoint(e.getX(i),e.getY(i),pval(e.getPressure(i),stylus(e,i)));}
        void finishStroke(){
            if(active!=null){
                if(!active.points.isEmpty()){
                    if(!active.erase)drawLive(ic,active);
                    strokes.add(active);active=null;markDirty();
                }else active=null;
            }
            pointer=-1;resetLive();if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(false);invalidate();
        }
        void cancelStroke(){active=null;pointer=-1;resetLive();if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(false);fingers=false;multi=false;rebuildInk();}
        @Override public boolean onHoverEvent(MotionEvent event){
            if(stylus(event,event.getActionIndex())){
                penHovering=event.getActionMasked()!=MotionEvent.ACTION_HOVER_EXIT;
                penGuardUntil=SystemClock.uptimeMillis()+200;
                fingers=false;multi=false;
            }
            return super.onHoverEvent(event);
        }
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);
            paint.reset();paint.setFilterBitmap(true);
            drawingBounds.set(left(),top(),left()+side(),top()+side());
            canvas.save();canvas.clipRect(0,0,getWidth(),getHeight());
            canvas.drawBitmap(guide,null,drawingBounds,paint);
            canvas.drawBitmap(ink,null,drawingBounds,paint);
            if(active!=null&&!active.erase){
                // Completed 32-sample chunks stay immutable and cacheable.
                // Only the short tail changes during live writing.
                canvas.save();canvas.translate(drawingBounds.left,drawingBounds.top);
                canvas.scale(drawingBounds.width()/N,drawingBounds.height()/N);
                canvas.clipRect(0,0,N,N);drawLive(canvas,active);canvas.restore();
            }
            int highlight=selectedCell>=0?selectedCell:navigationCell;
            if(highlight>=0){
                boolean row=selectingRow&&selectedCell>=0;float cell=(N-56f)/cols,x=row?28:28+(highlight%cols)*cell,y=28+(highlight/cols)*cell;
                paint.reset();paint.setColor(0x55386452);
                canvas.drawRect(left()+x*side()/N,top()+y*side()/N,left()+(row?N-28:x+cell)*side()/N,top()+(y+cell)*side()/N,paint);
            }
            canvas.restore();
        }
        Bitmap composite(){Bitmap b=Bitmap.createBitmap(N,N,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);c.drawBitmap(guide,0,0,null);c.drawBitmap(ink,0,0,null);return b;}
        @Override public boolean onTouchEvent(MotionEvent e){int a=e.getActionMasked(),i=e.getActionIndex();if(resetting)return true;
            if(selectingCell){
                if(a==MotionEvent.ACTION_UP&&resetConfirmation!=null&&resetConfirmation.isShowing())return true;
                if(a==MotionEvent.ACTION_UP){float x=localX(e.getX(i)),y=localY(e.getY(i)),cell=(N-56f)/cols;
                    if(x>=28&&x<N-28&&y>=28&&y<N-28)confirmCellReset((int)((y-28)/cell)*cols+(int)((x-28)/cell));
                }
                if(a==MotionEvent.ACTION_CANCEL){selectingCell=false;selectingRow=false;selectedCell=-1;refresh();invalidate();}
                return true;
            }
            if(a==MotionEvent.ACTION_CANCEL){cancelStroke();return true;}if(pointer==-1&&penOnly&&!stylus(e,i)&&(penHovering||SystemClock.uptimeMillis()<penGuardUntil)){fingers=false;multi=false;return true;}
            if(a==MotionEvent.ACTION_DOWN||a==MotionEvent.ACTION_POINTER_DOWN){if(stylus(e,i)||(!penOnly&&a==MotionEvent.ACTION_DOWN)){if(pointer!=-1&&stylus(e,i)){if(activeStylus)return true;cancelStroke();}if(pointer==-1){fingers=false;multi=false;start(e,i);}return true;}if(pointer!=-1)return true;if(penOnly){if(a==MotionEvent.ACTION_DOWN){fingers=true;multi=false;downX=lastX=e.getX(i);downY=lastY=e.getY(i);}else multi=true;scale.onTouchEvent(e);return true;}}
            if(pointer!=-1){
                penGuardUntil=SystemClock.uptimeMillis()+200;int pi=e.findPointerIndex(pointer);
                boolean ending=(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_POINTER_UP)&&e.getPointerId(i)==pointer;
                if(ending&&Build.VERSION.SDK_INT>=33&&(e.getFlags()&MotionEvent.FLAG_CANCELED)!=0){cancelStroke();return true;}
                if(pi>=0&&(a==MotionEvent.ACTION_MOVE||ending)){
                    for(int h=0;h<e.getHistorySize();h++)addPoint(e.getHistoricalX(pi,h),e.getHistoricalY(pi,h),pval(e.getHistoricalPressure(pi,h),stylus(e,pi)));
                    float value=pval(e.getPressure(pi),stylus(e,pi));
                    if(ending&&active!=null&&!active.points.isEmpty())value=PenInput.releasePressure(e.getPressure(pi),active.points.get(active.points.size()-1).p,pressure,stylus(e,pi));
                    addPoint(e.getX(pi),e.getY(pi),value);
                }
                if(ending)finishStroke();return true;
            }
            if(fingers&&penOnly){scale.onTouchEvent(e);if(a==MotionEvent.ACTION_MOVE&&e.getPointerCount()==1&&zoom>1&&!multi){panX+=e.getX()-lastX;panY+=e.getY()-lastY;lastX=e.getX();lastY=e.getY();clampPan();invalidate();}if(a==MotionEvent.ACTION_UP){float dx=e.getX()-downX,dy=e.getY()-downY;if(!multi&&zoom<=1.01f&&Math.abs(dx)>dp(60)&&Math.abs(dx)>Math.abs(dy)*1.5f)move(page+(dx<0?1:-1));fingers=false;multi=false;performClick();}return true;}return true;}
        @Override public boolean performClick(){super.performClick();return true;}
    }
}
