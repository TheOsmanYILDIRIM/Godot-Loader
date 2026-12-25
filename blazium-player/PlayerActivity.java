package app.blazium.editor;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.graphics.Color;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;

public final class PlayerActivity extends Activity {
    private static final int PICK = 31;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private TextView status, log;
    private Button play, prepare, importButton, logsButton, share;
    private String selected = "";
    private String lastLog = "";
    private String logText = "";
    private boolean importing = false;
    private android.content.SharedPreferences prefs;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("player", MODE_PRIVATE);
        selected = prefs.getString("project", "");
        lastLog = prefs.getString("log", "");
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        int pad = (int)(20 * getResources().getDisplayMetrics().density);
        panel.setPadding(pad,pad,pad,pad);
        panel.setBackgroundColor(Color.rgb(22,29,30));
        TextView title = new TextView(this);
        title.setText("BLAZIUM PLAYER");
        title.setTextColor(Color.rgb(228,217,179)); title.setTextSize(26);
        panel.addView(title);
        status = new TextView(this); status.setTextColor(Color.WHITE); status.setTextSize(16);
        panel.addView(status);
        importButton = button(panel,"PROJE ZIP AÇ",v -> pick());
        play = button(panel,"TAM EKRAN OYNA",v -> consentRun(false));
        prepare = button(panel,"VARLIKLARI İÇE AKTAR",v -> consentRun(true));
        logsButton = button(panel,"SON OTURUM LOGLARI",v -> readLogs());
        share = button(panel,"LOGLARI PAYLAŞ",v -> {
            if (logText.isEmpty()) { toast("Önce logları oku."); return; }
            Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,logText);
            startActivity(Intent.createChooser(send,"Oyun logu"));
        });
        ScrollView scroll = new ScrollView(this);
        log = new TextView(this); log.setTextColor(Color.LTGRAY); log.setTextSize(12); log.setTextIsSelectable(true);
        scroll.addView(log);
        panel.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(panel); refresh(); incoming(getIntent());
    }
    private Button button(LinearLayout panel, String label, View.OnClickListener listener) {
        Button b = new Button(this); b.setText(label); b.setMinHeight((int)(48*getResources().getDisplayMetrics().density));
        b.setOnClickListener(listener); panel.addView(b,new LinearLayout.LayoutParams(-1,-2)); return b;
    }
    private void toast(String text) { Toast.makeText(this,text,Toast.LENGTH_LONG).show(); }
    private void refresh() {
        boolean valid = !selected.isEmpty() && new File(selected,"project.godot").isFile();
        status.setText(importing ? "Proje açılıyor…" : valid ? "Hazır: " + new File(selected).getName() : "Bir proje ZIP dosyası seç. PCK/APK gerekmez.");
        importButton.setEnabled(!importing); play.setEnabled(valid&&!importing); prepare.setEnabled(valid&&!importing);
    }
    private void pick() {
        Intent in = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(in,PICK);
    }
    @Override protected void onNewIntent(Intent in) { super.onNewIntent(in); setIntent(in); incoming(in); }
    private void incoming(Intent in) {
        if (in == null) return;
        Uri uri = null;
        if (Intent.ACTION_VIEW.equals(in.getAction())) uri=in.getData();
        else if(Intent.ACTION_SEND.equals(in.getAction())) uri=(Uri)in.getParcelableExtra(Intent.EXTRA_STREAM);
        if(uri!=null && ("content".equals(uri.getScheme()) || "file".equals(uri.getScheme()))) {
            Uri source=uri;
            new AlertDialog.Builder(this).setTitle("Proje içe aktar").setMessage("Yalnızca güvendiğin oyunları çalıştır. ZIP önce uygulamanın özel alanına kopyalanır.")
                .setNegativeButton("İptal",null).setPositiveButton("İçe aktar",(d,w)->importZip(source)).show();
        }
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request==PICK && result==RESULT_OK && data!=null && data.getData()!=null) importZip(data.getData());
    }
    private void importZip(Uri uri) {
        if(importing) return;
        importing=true; refresh();
        io.execute(()->{
            File dest=new File(getFilesDir(),"projects/"+UUID.randomUUID());
            try {
                if(!dest.mkdirs()) throw new IOException("Proje dizini oluşturulamadı");
                File root;
                try(InputStream input=getContentResolver().openInputStream(uri)) {
                    if(input==null) throw new IOException("Dosya okunamadı");
                    root=ProjectArchive.unpack(input,dest);
                }
                String path=root.getCanonicalPath();
                runOnUiThread(()->{selected=path; prefs.edit().putString("project",path).apply(); importing=false; refresh(); consentRun(false);});
            } catch(Exception e) {
                ProjectArchive.discard(dest);
                runOnUiThread(()->{importing=false; refresh(); toast("ZIP reddedildi: "+e.getMessage());});
            }
        });
    }
    private void consentRun(boolean importingAssets) {
        if(selected.isEmpty() || !new File(selected,"project.godot").isFile()) return;
        new AlertDialog.Builder(this).setTitle(importingAssets?"Varlıkları hazırla":"Projeyi çalıştır")
          .setMessage("Oyun ve eklentileri yerel kod çalıştırabilir. Yalnızca güvendiğin projeleri aç.")
          .setNegativeButton("İptal",null).setPositiveButton(importingAssets?"Hazırla":"Oyna",(d,w)->launch(importingAssets)).show();
    }
    private void launch(boolean importingAssets) {
        File dir=new File(getFilesDir(),"session-logs");
        if(!dir.isDirectory()&&!dir.mkdirs()){toast("Log dizini oluşturulamadı");return;}
        lastLog=new File(dir,new SimpleDateFormat("yyyyMMdd-HHmmss-SSS",Locale.US).format(new Date())+".log").getAbsolutePath();
        prefs.edit().putString("log",lastLog).apply();
        ArrayList<String> args=new ArrayList<>(Arrays.asList("--path",selected,"--log-file",lastLog,"--verbose"));
        if(importingAssets) args.addAll(Arrays.asList("--editor","--headless","--import"));
        else args.add("--fullscreen");
        // These components are non-exported; never forward command-line extras from external intents.
        Intent game=new Intent(this,importingAssets?GodotEditor.class:GodotGame0.class);
        game.putExtra("command_line_params",args.toArray(new String[0]));
        game.putExtra("new_launch_requested",true);
        game.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { startActivity(game); } catch(Exception e){toast("Başlatılamadı: "+e.getMessage());}
    }
    private static String tail(File path,int limit) throws IOException {
        if(!path.isFile()) return "(Motor henüz log dosyası yazmadı.)";
        try(RandomAccessFile f=new RandomAccessFile(path,"r")){
            int n=(int)Math.min(f.length(),limit); byte[] b=new byte[n];
            f.seek(f.length()-n); f.readFully(b);return new String(b,StandardCharsets.UTF_8);
        }
    }
    private void readLogs() {
        final String path=lastLog;
        io.execute(()->{
            StringBuilder out=new StringBuilder("BLAZIUM PLAYER 0.9.125 | ARM64\n");
            out.append("Android API ").append(Build.VERSION.SDK_INT).append("\n");
            try{out.append("\nENGINE LOG\n").append(tail(new File(path),96*1024));}
            catch(Exception e){out.append("\nLog okunamadı: ").append(e);}
            if(Build.VERSION.SDK_INT>=30) {
                try {
                    ActivityManager am=getSystemService(ActivityManager.class);
                    for(ApplicationExitInfo info:am.getHistoricalProcessExitReasons(getPackageName(),0,12)){
                        if(info.getProcessName()!=null&&(info.getProcessName().endsWith(":GodotGame0")||info.getProcessName().endsWith(":ProjectImport")))
                            out.append("\nEXIT ").append(info.getTimestamp()).append(" reason=").append(info.getReason()).append(" status=").append(info.getStatus()).append(" ").append(info.getDescription());
                    }
                }catch(Exception e){out.append("\nExit bilgisi: ").append(e.getMessage());}
            }
            // Android permits reading app-owned log messages only. No global log permission is requested.
            try {
                java.lang.Process p=new ProcessBuilder("logcat","-d","-t","350","--uid="+android.os.Process.myUid()).redirectErrorStream(true).start();
                try(BufferedReader reader=new BufferedReader(new InputStreamReader(p.getInputStream(),StandardCharsets.UTF_8))){
                    out.append("\n\nAPP LOGCAT\n"); String line; int chars=0;
                    while((line=reader.readLine())!=null && chars<64000){out.append(line).append('\n');chars+=line.length();}
                } finally {p.destroy();}
            }catch(Exception e){out.append("\nLogcat unavailable: ").append(e.getMessage());}
            String result=out.toString();
            runOnUiThread(()->{logText=result;log.setText(result);});
        });
    }
    @Override protected void onDestroy(){super.onDestroy();io.shutdown();}
}
