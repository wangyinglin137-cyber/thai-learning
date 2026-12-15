package app.ling.window;
import android.app.*;
import android.os.*;
import android.widget.*;
import android.content.*;
import android.provider.Settings;
import android.graphics.*;
import com.google.mlkit.nl.translate.*;
public class Main extends Activity {
 static final String[] codes={"th","zh","en","ja","ko","vi","fr","de"};
 static final String[] names={"泰语","中文","英语","日语","韩语","越南语","法语","德语"};
 LinearLayout box;
 TextView status;
 Button start; int request;
 SharedPreferences prefs;
 TextView label(String s,int size){
  TextView t=new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(0xff153345);
  t.setPadding(0,28,0,16); box.addView(t);return t;
 }
 Spinner pick(String title,int index,boolean auto){
  String[] options=names;if(auto){options=java.util.Arrays.copyOf(names,9);options[8]="自动识别";}
  label(title,15);Spinner s=new Spinner(this);
  s.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,options));
  s.setSelection(index);box.addView(s);return s;
 }
 Button button(String text){
  Button b=new Button(this);b.setText(text);b.setTextColor(Color.WHITE);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff006961));box.addView(b);return b;
 }
 protected void onCreate(Bundle state){
  super.onCreate(state);
  prefs=getSharedPreferences("cfg",0);
  ScrollView scroll=new ScrollView(this);box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);
  int pad=(int)(24*getResources().getDisplayMetrics().density);box.setPadding(pad,pad,pad,pad);
  scroll.setBackgroundColor(0xfff2f8f7);scroll.addView(box);setContentView(scroll);
  label("随屏译·阅读",32).setTypeface(Typeface.DEFAULT_BOLD);
  label(getString(R.string.notice)+" 自动模式按文本框识别，首次遇到新语言会联网下载语言包，可能消耗移动流量。请先开启无障碍服务，再回到这里启动。",16);
  Spinner from=pick("原文语言",prefs.getInt("from",8),true),to=pick("翻译成",prefs.getInt("to",1),false);
  CheckBox protect=new CheckBox(this);protect.setText("Facebook 保留作者姓名和昵称");protect.setChecked(prefs.getBoolean("protect",true));box.addView(protect);
  label("保留原文 · 每行一个姓名",15);
  EditText namesInput=new EditText(this);namesInput.setHint("例如 Somchai 或 สมชาย");namesInput.setText(prefs.getString("keep",""));box.addView(namesInput);
  label("中文纠错词表 · 每行一条完整短句",15);
  EditText words=new EditText(this);words.setHint("สนใจครับ=我有兴趣");words.setText(prefs.getString("words",""));box.addView(words);
  label("启动时保存设置。长按悬浮球可查看中外文对照。",14);
  status=label("",16);
  button("打开无障碍设置").setOnClickListener(v->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
  start=button("准备语言包并启动");
  start.setOnClickListener(v->{
   int a=from.getSelectedItemPosition(),b=to.getSelectedItemPosition();
   if(a==b){status.setText("请选择不同的语言");return;}
   if(Lens.live==null){status.setText("请先在无障碍设置中启用随屏译·阅读");return;}
   prefs.edit().putBoolean("protect",protect.isChecked()).putString("keep",namesInput.getText().toString()).putString("words",words.getText().toString()).apply();
   int id=++request;Lens.live.stopLens();start.setEnabled(false);status.setText("正在准备语言包，请保持联网…");
   if(a==8){
    start.setEnabled(true);prefs.edit().putInt("from",a).putInt("to",b).apply();
    Lens.live.begin(a,b);refresh();moveTaskToBack(true);return;
   }
   Translator tr=client(a,b);
   tr.downloadModelIfNeeded().addOnCompleteListener(task->{
    tr.close();if(id!=request||isDestroyed()||isFinishing())return;
    start.setEnabled(true);
    if(!task.isSuccessful()){status.setText("下载失败，请检查网络和 Google 服务后重试");return;}
    if(Lens.live==null){status.setText("服务已断开，请重新启用");return;}
    prefs.edit().putInt("from",a).putInt("to",b).apply();
    Lens.live.begin(a,b);refresh();moveTaskToBack(true);
   });
  });
  button("停止翻译").setOnClickListener(v->{request++;start.setEnabled(true);if(Lens.live!=null)Lens.live.stopLens();refresh();});
  label("切换到目标应用后，轻点「译」暂停或继续，拖动移位，长按松开调整透明度或停止翻译。处理隐私信息前请停止。",15);
  label("Translated by Google",13);
 }
 static Translator client(int a,int b){return Translation.getClient(new TranslatorOptions.Builder().setSourceLanguage(codes[a]).setTargetLanguage(codes[b]).build());}
 protected void onResume(){super.onResume();refresh();}
 void refresh(){if(start.isEnabled())status.setText(Lens.live==null?"无障碍服务未连接":Lens.live.layer==null?"服务已连接 · 待启动":"翻译会话已启动");}
}

