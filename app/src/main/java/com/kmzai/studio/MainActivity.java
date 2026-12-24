package com.kmzai.studio;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.view.View;
import android.widget.*;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

public class MainActivity extends Activity {
    private static final int PICK=10, SAVE=11, MAX=50*1024*1024;
    private final int ink=Color.rgb(235,244,250), muted=Color.rgb(156,174,191), mint=Color.rgb(103,229,193), bg=Color.rgb(15,24,38);
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private TextView selected,status;
    private EditText endpoint,access;
    private Button choose,start,save;
    private CheckBox rights;
    private ProgressBar progress;
    private Uri video;
    private File result;
    private volatile boolean closed;
    private int dp(int n){ return (int)(getResources().getDisplayMetrics().density*n+.5f); }
    private GradientDrawable shape(int color,int radius){
        GradientDrawable d=new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius)); return d;
    }
    private TextView text(String str,int size,int color,boolean bold){
        TextView t=new TextView(this); t.setText(str); t.setTextSize(size); t.setTextColor(color);
        if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD); return t;
    }
    private void add(LinearLayout p,View v,int top){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2); lp.topMargin=dp(top); p.addView(v,lp);
    }
    private Button button(String s,boolean primary){
        Button b=new Button(this); b.setAllCaps(false); b.setText(s); b.setTextSize(16);
        b.setTextColor(primary?bg:ink); b.setBackgroundTintList(ColorStateList.valueOf(primary?mint:Color.rgb(43,62,82))); return b;
    }
    private EditText field(String hint, boolean secret){
        EditText e=new EditText(this); e.setSingleLine(); e.setHint(hint); e.setTextSize(14);
        e.setTextColor(ink); e.setHintTextColor(muted); e.setPadding(dp(12),dp(12),dp(12),dp(12));
        e.setBackground(shape(Color.rgb(37,53,72),10));
        e.setInputType(secret?InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD:InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        e.setSaveEnabled(false); return e;
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().setStatusBarColor(bg); getWindow().setNavigationBarColor(bg);
        ScrollView scroll=new ScrollView(this); scroll.setFillViewport(true); scroll.setBackgroundColor(bg);
        LinearLayout page=new LinearLayout(this); page.setOrientation(1); page.setPadding(dp(22),dp(48),dp(22),dp(38)); scroll.addView(page);
        add(page,text("KMZ AI",34,mint,true),0);
        add(page,text("Every Movie. Every Language.",15,muted,false),4);
        add(page,text("English → Hausa",26,ink,true),30);
        add(page,text("Private dubbing prototype • MP4 up to 2 minutes / 50 MB",14,muted,false),5);
        LinearLayout card=new LinearLayout(this); card.setOrientation(1); card.setPadding(dp(16),dp(16),dp(16),dp(16)); card.setBackground(shape(Color.rgb(28,42,59),18));
        add(page,card,22);
        choose=button("Choose MP4 video",false); add(card,choose,0);
        selected=text("No video selected",14,muted,false); add(card,selected,8);
        rights=new CheckBox(this); rights.setText("I own this video or have permission to dub it."); rights.setTextColor(ink); rights.setButtonTintList(ColorStateList.valueOf(mint)); add(card,rights,10);
        add(card,text("Private server connection",17,ink,true),15);
        add(card,text("A hosted HTTPS dubbing server and its access code are required. No AI provider tokens belong in this app.",13,muted,false),5);
        endpoint=field("https://your-server.example",false); add(card,endpoint,8);
        access=field("Private server access code",true); add(card,access,8);
        start=button("Translate to Hausa",true); add(card,start,16);
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal); progress.setMax(100); progress.setProgressTintList(ColorStateList.valueOf(mint)); add(card,progress,12);
        status=text("Ready to select a video. Server not connected.",14,ink,false); add(card,status,10);
        save=button("Save Hausa video",false); save.setEnabled(false); add(card,save,10);
        add(page,text("Experimental: translation and voice may contain errors. Original soundtrack is replaced; lip sync, multiple voices and full films are not supported.",13,muted,false),20);
        choose.setOnClickListener(v->{ Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT); i.setType("video/mp4"); i.addCategory(Intent.CATEGORY_OPENABLE); startActivityForResult(i,PICK); });
        start.setOnClickListener(v->begin());
        save.setOnClickListener(v->{ if(result==null)return; Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT); i.setType("video/mp4"); i.addCategory(Intent.CATEGORY_OPENABLE); i.putExtra(Intent.EXTRA_TITLE,"KMZ-Hausa.mp4"); startActivityForResult(i,SAVE); });
        setContentView(scroll);
        if(android.os.Build.VERSION.SDK_INT>=23)scroll.setOnApplyWindowInsetsListener((v,insets)->{page.setPadding(dp(22),dp(24)+insets.getSystemWindowInsetTop(),dp(22),dp(24)+insets.getSystemWindowInsetBottom());return insets;});
    }
    private void show(String msg,int pct){
        runOnUiThread(()->{if(!closed){status.setText(msg); progress.setProgress(pct);}});
    }
    private void busy(boolean value){
        choose.setEnabled(!value); start.setEnabled(!value); rights.setEnabled(!value);
        endpoint.setEnabled(!value); access.setEnabled(!value); save.setEnabled(!value&&result!=null);
    }
    private void begin(){
        if(video==null){show("Choose a video first.",0);return;}
        if(!rights.isChecked()){show("Confirm you have permission to dub this video.",0);return;}
        final String base=endpoint.getText().toString().trim().replaceAll("/+$","");
        final String code=access.getText().toString().trim();
        try{
            URI u=URI.create(base);
            if(!"https".equalsIgnoreCase(u.getScheme())||u.getHost()==null||u.getUserInfo()!=null||u.getQuery()!=null||u.getFragment()!=null||!(u.getPath()==null||u.getPath().isEmpty()))throw new IllegalArgumentException();
        }catch(Exception e){show("Enter the private HTTPS server address (no path).",0);return;}
        if(code.length()<32){show("Enter the private server access code.",0);return;}
        if(result!=null){result.delete();result=null;}
        busy(true);
        final Uri input=video;
        worker.submit(()->{
            File staging=null,download=null;
            try{
                show("Checking private server…",0);
                JSONObject health=jsonRequest(base+"/v1/health",code);
                if(!"KMZ AI".equals(health.optString("service"))||!"ha".equals(health.optString("language")))throw new IOException("This is not a compatible KMZ server.");
                staging=File.createTempFile("kmz-upload-",".mp4",getCacheDir());
                show("Preparing video…",0);
                try(InputStream in=getContentResolver().openInputStream(input); OutputStream out=new FileOutputStream(staging)){
                    if(in==null)throw new IOException("Cannot read the selected video.");
                    transfer(in,out,MAX,null);
                }
                if(staging.length()==0)throw new IOException("The selected video is empty.");
                HttpURLConnection c=connect(base+"/v1/jobs",code);
                JSONObject job;
                try{
                    c.setRequestMethod("POST"); c.setDoOutput(true);
                    c.setRequestProperty("Content-Type","video/mp4"); c.setRequestProperty("X-KMZ-Rights","confirmed");
                    c.setFixedLengthStreamingMode(staging.length());
                    try(InputStream in=new FileInputStream(staging); OutputStream out=c.getOutputStream()){
                        final long bytes=staging.length();
                        transfer(in,out,MAX,n->show("Uploading… "+(n*100/bytes)+"%",(int)(n*100/bytes)));
                    }
                    job=response(c);
                }finally{c.disconnect();}
                String id=job.getString("id");
                if(!id.matches("[0-9a-f]{32}"))throw new IOException("Invalid server response.");
                String jobUrl=base+"/v1/jobs/"+id;
                long deadline=System.currentTimeMillis()+30*60*1000L;
                while(true){
                    if(closed||Thread.currentThread().isInterrupted())throw new IOException("Cancelled.");
                    if(System.currentTimeMillis()>deadline)throw new IOException("Processing timed out. The server may still be working.");
                    JSONObject state=jsonRequest(jobUrl,code);
                    String stage=state.getString("state");
                    if(stage.equals("failed"))throw new IOException(state.optString("error","Dubbing failed."));
                    if(stage.equals("complete"))break;
                    show(stageText(stage),state.optInt("progress")); Thread.sleep(2500);
                }
                show("Downloading Hausa video…",95);
                download=File.createTempFile("kmz-result-",".mp4",getCacheDir());
                HttpURLConnection d=connect(jobUrl+"/video",code);
                try{
                    if(d.getResponseCode()!=200){response(d);throw new IOException("Download failed.");}
                    try(InputStream in=d.getInputStream();OutputStream out=new FileOutputStream(download)){transfer(in,out,150L*1024*1024,null);}
                }finally{d.disconnect();}
                if(download.length()==0)throw new IOException("The downloaded video was empty.");
                File completed=download; download=null;
                runOnUiThread(()->{if(closed){completed.delete();return;} result=completed;status.setText("Hausa video ready. Tap Save Hausa video.");progress.setProgress(100);busy(false);});
            }catch(Exception e){
                show(e instanceof IOException ? "Could not complete: "+e.getMessage() : "Could not complete. Check the server and try again.",0);
                runOnUiThread(()->{if(!closed)busy(false);});
            }finally{if(staging!=null)staging.delete();if(download!=null)download.delete();}
        });
    }
    private String stageText(String s){
        switch(s){case "loading_models":return "Loading AI models (first run may take longer)…";case "extracting":return "Extracting audio…";case "transcribing":return "Recognizing English speech…";case "translating":return "Translating into Hausa…";case "synthesizing":return "Generating Hausa speech…";case "combining":return "Combining video and Hausa audio…";default:return "Waiting for server…";}
    }
    private HttpURLConnection connect(String url,String code)throws IOException{
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setInstanceFollowRedirects(false); c.setConnectTimeout(15000); c.setReadTimeout(60000);
        c.setRequestProperty("Authorization","Bearer "+code); return c;
    }
    private JSONObject jsonRequest(String url,String code)throws Exception{
        HttpURLConnection c=connect(url,code);try{return response(c);}finally{c.disconnect();}
    }
    private JSONObject response(HttpURLConnection c)throws Exception{
        int status=c.getResponseCode(); boolean ok=status>=200&&status<300;
        InputStream stream=ok?c.getInputStream():c.getErrorStream();
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        if(stream!=null)try(InputStream in=stream){transfer(in,out,65536,null);}
        JSONObject data;
        try{data=new JSONObject(out.toString("UTF-8"));}catch(Exception e){throw new IOException("Unexpected server response (HTTP "+status+").");}
        if(!ok)throw new IOException(data.optString("error","Server error (HTTP "+status+")."));
        return data;
    }
    private interface OnBytes{void update(long n);}
    private void transfer(InputStream in,OutputStream out,long max,OnBytes callback)throws IOException{
        byte[] buf=new byte[65536];long total=0,last=0;int n;
        while((n=in.read(buf))!=-1){if(closed||Thread.currentThread().isInterrupted())throw new IOException("Cancelled.");total+=n;if(total>max)throw new IOException("File exceeds the size limit.");out.write(buf,0,n);if(callback!=null&&total-last>=262144){callback.update(total);last=total;}}
        if(callback!=null)callback.update(total);
    }
    @Override protected void onActivityResult(int req,int res,Intent data){
        super.onActivityResult(req,res,data); if(res!=RESULT_OK||data==null||data.getData()==null)return;
        if(req==PICK){
            video=data.getData();String name="Selected MP4";
            try(Cursor c=getContentResolver().query(video,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst())name=c.getString(0);}catch(Exception ignored){}
            selected.setText(name); rights.setChecked(false);
            if(result!=null){result.delete();result=null;}save.setEnabled(false);show("Ready to translate when the server is connected.",0);
        }else if(req==SAVE&&result!=null){
            File source=result; Uri target=data.getData(); busy(true);
            worker.submit(()->{try(InputStream in=new FileInputStream(source);OutputStream out=getContentResolver().openOutputStream(target)){
                if(out==null)throw new IOException("Cannot open destination.");transfer(in,out,150L*1024*1024,null);show("Saved Hausa video.",100);
            }catch(Exception e){show("Could not save. Choose another destination.",100);}finally{runOnUiThread(()->{if(!closed)busy(false);});}});
        }
    }
    @Override protected void onDestroy(){closed=true;worker.shutdownNow();if(result!=null)result.delete();super.onDestroy();}
}
