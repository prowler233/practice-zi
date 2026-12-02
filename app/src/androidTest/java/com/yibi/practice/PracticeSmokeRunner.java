package com.yibi.practice;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.app.AlertDialog;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Runs only in the isolated CI emulator. No production data is used. */
public final class PracticeSmokeRunner extends Instrumentation {
    private MainActivity activity;
    private int passed;
    private final java.util.ArrayList<String> importedFontIds=new java.util.ArrayList<>();
    private final java.util.concurrent.atomic.AtomicBoolean completed=new java.util.concurrent.atomic.AtomicBoolean();
    private java.util.Timer watchdog;
    private void complete(int code,Bundle result){
        if(completed.compareAndSet(false,true)){if(watchdog!=null)watchdog.cancel();finish(code,result);}
    }
    private static final String STROKE="[{\"c\":-13617615,\"w\":8,\"e\":false,\"p\":[[300,300,1],[400,400,1]]}]";
    @Override public void onCreate(Bundle arguments){super.onCreate(arguments);start();}
    @Override public void onStart(){
        Bundle result=new Bundle();
        watchdog=new java.util.Timer("practice-smoke-timeout",true);
        watchdog.schedule(new java.util.TimerTask(){public void run(){
            Bundle failure=new Bundle();StringBuilder trace=new StringBuilder("YIBI_SMOKE_FAILED: test timeout\n");
            for(java.util.Map.Entry<Thread,StackTraceElement[]> item:Thread.getAllStackTraces().entrySet()){
                trace.append(item.getKey().getName()).append('\n');
                for(StackTraceElement frame:item.getValue())trace.append("  ").append(frame).append('\n');
            }
            failure.putString("stream",trace.toString());complete(Activity.RESULT_CANCELED,failure);
        }},120000);
        try {
            Intent intent=new Intent(getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity=(MainActivity)startActivitySync(intent);
            waitForIdleSync();
            require(activity.sheet.getWidth()>0,"Canvas was not laid out");
            onMain(()->{activity.pressure=false;activity.sheet.resetZoom();});
            testFontOptions();
            testRawSamplesAndPendingPage();
            testConfirmationAndPageReset();
            testBookAndAllReset();
            testWriteAgainAndCancelledEraser();
            testCellReset();
            testBookSettingsAndReference();
            testFontIsolationMigrationAndFullScreen();
            result.putString("stream","YIBI_SMOKE_PASSED="+passed+"\n");
            complete(Activity.RESULT_OK,result);
        } catch(Throwable error) {
            result.putString("stream","YIBI_SMOKE_FAILED: "+android.util.Log.getStackTraceString(error));
            complete(Activity.RESULT_CANCELED,result);
        }
    }
    private void require(boolean value,String message){if(!value)throw new AssertionError(message);}
    private void onMain(Runnable action){
        java.util.concurrent.atomic.AtomicReference<Throwable> failure=new java.util.concurrent.atomic.AtomicReference<>();
        runOnMainSync(()->{try{action.run();}catch(Throwable error){failure.set(error);}});
        if(failure.get()!=null)throw new AssertionError("Main-thread test assertion failed",failure.get());
    }
    private void drain() throws Exception {activity.io.submit(()->{}).get(10,TimeUnit.SECONDS);waitForIdleSync();}
    private String read(File file) throws Exception {return new String(java.nio.file.Files.readAllBytes(file.toPath()),StandardCharsets.UTF_8);}
    private void write(File file,String data) throws Exception {activity.atomic(file,data.getBytes(StandardCharsets.UTF_8));}
    private MotionEvent event(int action,float x,float y){
        MotionEvent.PointerProperties property=new MotionEvent.PointerProperties();property.id=0;property.toolType=MotionEvent.TOOL_TYPE_STYLUS;
        MotionEvent.PointerCoords point=new MotionEvent.PointerCoords();point.x=x;point.y=y;point.pressure=.5f;point.size=.1f;
        long now=SystemClock.uptimeMillis();
        return MotionEvent.obtain(now,now,action,1,new MotionEvent.PointerProperties[]{property},new MotionEvent.PointerCoords[]{point},0,0,1,1,0,0,InputDevice.SOURCE_STYLUS,0);
    }
    private void touch(int action,float fraction){
        MotionEvent motion=event(action,activity.sheet.left()+activity.sheet.side()*fraction,activity.sheet.top()+activity.sheet.side()*fraction);
        activity.sheet.onTouchEvent(motion);motion.recycle();
    }
    private void stroke(){touch(MotionEvent.ACTION_DOWN,.25f);touch(MotionEvent.ACTION_MOVE,.3f);touch(MotionEvent.ACTION_UP,.35f);}
    private void testFontOptions() throws Exception {
        onMain(()->activity.showFonts());waitForIdleSync();
        onMain(()->{
            require(activity.fontChooser.isShowing(),"Font chooser is not visible");
            require(activity.fontChooser.getListView().getAdapter().getCount()==2,"Unimported font placeholders are still displayed");
            activity.fontChooser.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        });
        String selected=activity.selectedFont;
        File bad=new File(activity.getCacheDir(),"not-a-font.ttf");write(bad,"invalid font");
        boolean rejected=false;try{activity.readFont(bad);}catch(java.io.IOException expected){rejected=true;}
        require(rejected,"Invalid font silently fell back to a system font");
        File fixture=new File(activity.getCacheDir(),"font-fixture.ttf");
        try(java.io.InputStream input=activity.getAssets().open("practice-font.ttf");java.io.OutputStream output=new java.io.FileOutputStream(fixture)){
            byte[] buffer=new byte[65536];int length;while((length=input.read(buffer))!=-1)output.write(buffer,0,length);
        }
        for(int index=0;index<3;index++){
            final String name="测试字体"+index;final String activeBefore=activity.selectedFont;
            onMain(()->activity.onActivityResult(MainActivity.FONT,Activity.RESULT_OK,new Intent().setData(android.net.Uri.fromFile(fixture))));drain();
            require(activity.selectedFont.equals(activeBefore),"Import unexpectedly changed active font");
            final String id=new java.util.ArrayList<>(activity.fontOptions().keySet()).get(activity.fontOptions().size()-1);
            require(id.startsWith("import_")&&!importedFontIds.contains(id),"Import overwrote an existing font identity");
            importedFontIds.add(id);
            require(activity.fontFile(id).isFile(),"Font was not imported before naming");
            onMain(()->{
                require(activity.fontNaming.isShowing(),"Post-import naming prompt was not shown");
                ((android.widget.EditText)activity.fontNaming.findViewById(android.R.id.edit)).setText(name);
                activity.fontNaming.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
                require(name.equals(activity.fontOptions().get(id)),"New name was not saved");activity.selectFont(id);require(name.equals(activity.fontLabel),"Selected font name was not applied");
                activity.loadFont();require(activity.selectedFont.equals(id)&&name.equals(activity.fontLabel),"Named font was not restored");
            });
        }
        for(String id:importedFontIds)require(activity.fontFile(id).isFile(),"Later import replaced an earlier font");
        // An older slot file remains usable after upgrading to the new catalog.
        java.nio.file.Files.copy(fixture.toPath(),activity.fontFile("founder").toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        onMain(()->{require(activity.fontOptions().containsKey("founder"),"Legacy imported font was hidden");activity.selectFont("founder");require(activity.selectedFont.equals("founder"),"Legacy selection was lost");activity.selectFont(selected);});
        passed++;
    }
    private void testRawSamplesAndPendingPage() throws Exception {
        onMain(()->{
            touch(MotionEvent.ACTION_DOWN,.25f);touch(MotionEvent.ACTION_MOVE,.3f);
            android.graphics.Bitmap live=android.graphics.Bitmap.createBitmap(activity.sheet.getWidth(),activity.sheet.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);
            activity.sheet.draw(new android.graphics.Canvas(live));live.recycle();
            touch(MotionEvent.ACTION_UP,.35f);
        });
        require(activity.sheet.strokes.size()==1,"Pen stroke not committed");
        MainActivity.Stroke stroke=activity.sheet.strokes.get(0);
        require(stroke.points.size()==3,"Real samples were dropped or invented");
        for(int i=0;i<3;i++){
            float expected=(.25f+i*.05f)*MainActivity.Sheet.N;
            require(Math.abs(stroke.points.get(i).x-expected)<.01f,"Sample x was altered");
            require(Math.abs(stroke.points.get(i).y-expected)<.01f,"Sample y was altered");
            require(stroke.points.get(i).p==1,"Constant-width practice mode changed width");
        }
        CountDownLatch blocked=new CountDownLatch(1),release=new CountDownLatch(1);
        activity.io.execute(()->{blocked.countDown();try{release.await(10,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}});
        require(blocked.await(5,TimeUnit.SECONDS),"Worker blocker did not start");
        try {onMain(()->{activity.markDirty();activity.saveInk();activity.move(1);activity.move(0);require(activity.sheet.strokes.size()==1,"Quick page switch lost pending ink");});}
        finally {release.countDown();}
        drain();require(!read(activity.pageFile()).equals("[]"),"Pending ink was not persisted");passed++;
    }
    private void acceptReset(int scope) throws Exception {
        onMain(()->{
            activity.confirmReset(scope);
            require(activity.resetConfirmation.isShowing(),"Reset confirmation did not open");
            require(!activity.resetConfirmation.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled(),"Confirmation did not block rapid double taps");
        });
        SystemClock.sleep(800);
        onMain(()->{
            require(activity.resetConfirmation.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled(),"Confirmation never became available");
            activity.resetConfirmation.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        });
        drain();require(!activity.resetting,"Reset did not finish");
    }
    private void testConfirmationAndPageReset() throws Exception {
        File current=activity.pageFile(),next=new File(activity.inkDir,"basic_0_6_1.json"),otherMode=new File(activity.inkDir,"basic_1_4_0.json");
        write(next,STROKE);write(otherMode,STROKE);
        String before=read(current);
        onMain(()->activity.showReset());waitForIdleSync();
        require(read(current).equals(before),"Opening reset selector changed data");
        onMain(()->{
            require(activity.resetChooser.isShowing(),"Reset scope chooser did not open");
            android.widget.ListView options=activity.resetChooser.getListView();
            options.performItemClick(options.getChildAt(2),2,options.getAdapter().getItemId(2));
        });
        waitForIdleSync();
        onMain(()->{
            require(activity.resetConfirmation!=null&&activity.resetConfirmation.isShowing(),"Selecting current page skipped confirmation");
            activity.resetConfirmation.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        });
        require(read(current).equals(before),"Cancelling confirmation changed ink");
        acceptReset(PracticeReset.PAGE);
        require(read(current).equals("[]"),"Current page was not reset");
        require(read(next).equals(STROKE)&&read(otherMode).equals(STROKE),"Page reset changed another page or mode");
        require(activity.sheet.strokes.isEmpty(),"Reset left ink in memory");passed++;
    }
    private void testBookAndAllReset() throws Exception {
        File other=new File(activity.inkDir,"luo_0_6_0.json"),source=new File(activity.libraryDir,"smoke-source.data");
        write(other,STROKE);write(source,"preserve imported source");
        acceptReset(PracticeReset.BOOK);
        require(read(new File(activity.inkDir,"basic_1_4_0.json")).equals("[]"),"Book reset skipped another mode");
        require(read(other).equals(STROKE),"Book reset changed another book");
        acceptReset(PracticeReset.ALL);
        require(read(other).equals("[]"),"All reset skipped another book");
        require(read(source).equals("preserve imported source"),"Reset deleted an imported source");
        require(activity.page==0,"Full reset did not return to first page");
        for(String id:importedFontIds)require(activity.fontFile(id).isFile(),"All reset deleted imported font: "+id);
        passed++;
    }
    private void testWriteAgainAndCancelledEraser() throws Exception {
        onMain(()->{activity.eraser=false;stroke();activity.saveInk();});drain();
        require(activity.sheet.strokes.size()==1&&!read(activity.pageFile()).equals("[]"),"Cannot practice after reset");
        onMain(()->{
            int x=Math.round(.3f*MainActivity.Sheet.N);
            int original=activity.sheet.ink.getPixel(x,x);
            require(Color.alpha(original)>0,"Committed pen stroke is invisible");
            activity.eraser=true;touch(MotionEvent.ACTION_DOWN,.3f);
            require(Color.alpha(activity.sheet.ink.getPixel(x,x))==0,"Eraser did not erase live ink");
            touch(MotionEvent.ACTION_CANCEL,.3f);
            require(activity.sheet.ink.getPixel(x,x)==original,"Cancelled eraser permanently changed ink");
            require(activity.sheet.strokes.size()==1,"Cancelled eraser was saved");activity.eraser=false;
        });passed++;
    }
    private void testCellReset() throws Exception {
        onMain(()->{
            activity.changeLayout(0,6);activity.sheet.strokes.clear();
            MainActivity.Stroke across=new MainActivity.Stroke(MainActivity.INK,8,false);
            across.points.add(new MainActivity.Pt(100,100,1));across.points.add(new MainActivity.Pt(500,100,1));
            activity.sheet.strokes.add(across);activity.sheet.rebuildInk();activity.markDirty();
            activity.beginCellReset();activity.confirmCellReset(0);
            require(!activity.resetConfirmation.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled(),"Cell reset lacks rapid-tap protection");
            activity.resetConfirmation.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
            require(Color.alpha(activity.sheet.ink.getPixel(100,100))>0,"Cancelling erased a cell");
            activity.beginCellReset();activity.confirmCellReset(0);
        });
        SystemClock.sleep(800);
        onMain(()->activity.resetConfirmation.getButton(AlertDialog.BUTTON_POSITIVE).performClick());drain();
        onMain(()->{
            require(Color.alpha(activity.sheet.ink.getPixel(100,100))==0,"Selected cell was not erased");
            require(Color.alpha(activity.sheet.ink.getPixel(400,100))>0,"Cross-cell stroke was erased outside selected cell");
            activity.loadPage();
            require(Color.alpha(activity.sheet.ink.getPixel(100,100))==0,"Cell reset was not persisted");
            require(Color.alpha(activity.sheet.ink.getPixel(400,100))>0,"Persisted cell reset changed other cells");
            activity.sheet.strokes.remove(activity.sheet.strokes.size()-1);activity.sheet.rebuildInk();
            require(Color.alpha(activity.sheet.ink.getPixel(100,100))>0,"Cell reset cannot be undone");
        });drain();
        onMain(()->{
            activity.sheet.strokes.clear();MainActivity.Stroke line=new MainActivity.Stroke(MainActivity.INK,8,false);
            line.points.add(new MainActivity.Pt(100,100,1));line.points.add(new MainActivity.Pt(100,500,1));activity.sheet.strokes.add(line);activity.sheet.rebuildInk();activity.markDirty();
            activity.beginRegionReset(true);activity.confirmCellReset(0);
        });SystemClock.sleep(800);
        onMain(()->activity.resetConfirmation.getButton(AlertDialog.BUTTON_POSITIVE).performClick());drain();
        onMain(()->{
            require(Color.alpha(activity.sheet.ink.getPixel(100,100))==0,"Row reset left ink in selected row");
            require(Color.alpha(activity.sheet.ink.getPixel(100,400))>0,"Row reset erased another row");activity.loadPage();
            require(Color.alpha(activity.sheet.ink.getPixel(100,100))==0&&Color.alpha(activity.sheet.ink.getPixel(100,400))>0,"Row reset was not preserved on reload");
        });passed++;
    }
    private void testBookSettingsAndReference() throws Exception {
        onMain(()->{
            MainActivity.Book first=activity.book,second=activity.books.get(1);
            activity.selectFont("system");activity.changeLayout(1,4);activity.grid=1;activity.opacity=50;activity.savePrefs();
            activity.switchBook(second);activity.selectFont("wenkai");activity.changeLayout(0,8);activity.grid=2;activity.opacity=20;activity.savePrefs();
            activity.switchBook(first);
            require(activity.cols==4&&activity.mode==1&&activity.grid==1&&activity.opacity==50&&activity.selectedFont.equals("system"),"First book lost its settings");
            String ink=activity.sheet.strokes.toString();
            activity.referenceVisible=true;activity.sheet.rebuildGuide();android.graphics.Bitmap before=activity.sheet.guide.copy(android.graphics.Bitmap.Config.ARGB_8888,false);
            activity.toggleReference();
            require(!before.sameAs(activity.sheet.guide),"Hiding reference did not change guide");before.recycle();
            require(ink.equals(activity.sheet.strokes.toString()),"Reference toggle changed ink");
            activity.switchBook(second);
            require(activity.cols==8&&activity.mode==0&&activity.grid==2&&activity.opacity==20&&activity.selectedFont.equals("wenkai"),"Second book inherited first book settings");
            activity.switchBook(first);require(!activity.referenceVisible,"Reference visibility was not remembered per book");
        });passed++;
    }

    private void testFontIsolationMigrationAndFullScreen() throws Exception {
        onMain(()->{
            try{activity.register(activity.newBook("独立字体测试","text","天地玄黄宇宙洪荒日月盈昃辰宿列张",1));}catch(Exception error){throw new RuntimeException(error);}
            activity.selectFont("wenkai");activity.changeLayout(0,4);activity.grid=1;activity.opacity=33;activity.width=5;activity.savePrefs();stroke();activity.saveInk();
            File first=activity.pageFile();activity.selectFont("system");
            require(activity.sheet.strokes.isEmpty(),"Switching fonts displayed another font's ink");require(!first.equals(activity.pageFile()),"Fonts share a page file");
            activity.changeLayout(0,4);activity.grid=2;activity.opacity=66;activity.width=3;activity.savePrefs();stroke();activity.saveInk();
            activity.selectFont("wenkai");require(activity.sheet.strokes.size()==1&&activity.grid==1&&activity.opacity==33&&activity.width==5,"First font lost its ink or settings");
            activity.selectFont("system");require(activity.sheet.strokes.size()==1&&activity.grid==2&&activity.opacity==66&&activity.width==3,"Second font lost its ink or settings");
            activity.setFullScreen(true);require(activity.bar.getVisibility()==android.view.View.GONE&&activity.bottom.getVisibility()==android.view.View.GONE&&activity.exitFull.getVisibility()==android.view.View.VISIBLE,"Full screen leaves navigation chrome visible");
            require(activity.fullNavigation.getVisibility()==android.view.View.VISIBLE,"Full screen paging controls are missing");
            activity.switchBook(activity.books.get(0));activity.selectFont("wenkai");activity.changeLayout(0,4);activity.move(0);
            require(!activity.fullPrev.isEnabled(),"First-page back control is enabled");
            activity.fullNext.performClick();require(activity.page==1&&activity.fullPrev.isEnabled(),"Full-screen next page failed");
            activity.fullPrev.performClick();require(activity.page==0,"Full-screen previous page failed");activity.setFullScreen(false);
        });drain();
        onMain(()->{
            try{
                MainActivity.Book legacy=activity.newBook("升级测试","text","天地玄黄宇宙洪荒日月盈昃辰宿列张",1);activity.books.add(legacy);activity.persistBooks();
                activity.atomic(new File(activity.inkDir,legacy.id+"_1_4_0.json"),STROKE.getBytes(StandardCharsets.UTF_8));
                activity.prefs.edit().putString("book_"+legacy.id+"_font","system").putInt("book_"+legacy.id+"_mode",1).putInt("book_"+legacy.id+"_cols",4).putInt("book_"+legacy.id+"_grid",2).apply();
                activity.switchBook(legacy);require(activity.sheet.strokes.size()==1&&activity.mode==1&&activity.cols==4&&activity.grid==2,"Upgrade did not restore legacy ink and settings");
                activity.selectFont("wenkai");require(activity.sheet.strokes.isEmpty(),"Legacy ink leaked into a new font");
                activity.selectFont("system");require(activity.sheet.strokes.size()==1,"Legacy ink disappeared after switching back");
                activity.grid=3;activity.savePrefs();activity.migratePracticeSettings();activity.loadBookSettings();require(activity.grid==3,"Repeated migration overwrote newer settings");
                require(activity.fontOptions().size()>=5,"Upgrade lost imported font catalog");
            }catch(Exception error){throw new RuntimeException(error);}
        });drain();passed++;
    }

}
