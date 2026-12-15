package app.ling.window;
import android.accessibilityservice.*;
import android.view.accessibility.*;
import android.view.*;
import android.os.*;
import android.widget.*;
import android.graphics.*;
import android.content.*;
import android.util.LruCache;
import com.google.mlkit.nl.translate.Translator;
import java.util.*;
import com.google.mlkit.nl.languageid.*;
public class Lens extends AccessibilityService {
 static Lens live;
 int target;
 LanguageIdentifier detector;
 Map<Integer,Translator> clients=new HashMap<>();
 Set<Integer> ready=new HashSet<>(),loading=new HashSet<>();
 Map<Integer,Long> retry=new HashMap<>();
 LruCache<String,Integer> detected=new LruCache<>(400);
 WindowManager wm;
 FrameLayout layer;
 TextView dot;
 Handler h=new Handler(Looper.getMainLooper());
 LruCache<String,String> cache=new LruCache<>(400);
 boolean paused;
 int epoch,visited,source;
 String current="";
 int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
 protected void onServiceConnected(){live=this;wm=getSystemService(WindowManager.class);}
 WindowManager.LayoutParams params(int size,boolean pass){
  WindowManager.LayoutParams p=new WindowManager.LayoutParams(size,size,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
  WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|(pass?WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN:0),PixelFormat.TRANSLUCENT);
  p.gravity=pass?Gravity.TOP|Gravity.LEFT:Gravity.END|Gravity.CENTER_VERTICAL;return p;
 }
 void begin(int a,int b){
  stopLens();loadRules();source=a;target=b;
  if(a==8)detector=LanguageIdentification.getClient(new LanguageIdentificationOptions.Builder().setConfidenceThreshold(0.45f).build());
  else {clients.put(a,Main.client(a,b));ready.add(a);}paused=false;
  layer=new FrameLayout(this);layer.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);wm.addView(layer,params(-1,true));
  dot=new TextView(this);dot.setText("译");dot.setGravity(Gravity.CENTER);dot.setTextSize(17);dot.setTextColor(Color.WHITE);
  android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();bg.setShape(1);bg.setColor(0xff006961);dot.setBackground(bg);
  dot.setOnClickListener(v->{paused=!paused;dot.setText(paused?"续":"译");reset();if(!paused)schedule();});
  installDot();schedule();
 }
 LinearLayout menu;
 WindowManager.LayoutParams pos;
 SharedPreferences settings(){return getSharedPreferences("cfg",0);}
 void clampDot(){
  WindowMetrics metrics=wm.getCurrentWindowMetrics();
  Rect r=metrics.getBounds();
  Insets in=metrics.getWindowInsets().getInsetsIgnoringVisibility(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
  pos.x=Math.max(0,Math.min(pos.x,r.width()-in.left-in.right-pos.width));
  pos.y=Math.max(0,Math.min(pos.y,r.height()-in.top-in.bottom-pos.height));
 }
 public void onConfigurationChanged(android.content.res.Configuration c){
  super.onConfigurationChanged(c);
  if(dot!=null){clampDot();wm.updateViewLayout(dot,pos);if(!paused)schedule();}
 }
 void installDot(){
  pos=params(dp(44),false);pos.gravity=Gravity.TOP|Gravity.LEFT;
  pos.x=settings().getInt("x",wm.getCurrentWindowMetrics().getBounds().width());
  pos.y=settings().getInt("y",wm.getCurrentWindowMetrics().getBounds().height()/2-dp(44));
  clampDot();dot.setAlpha(settings().getInt("opacity",85)/100f);
  dot.setContentDescription("翻译开关，长按调整透明度");
  dot.setOnLongClickListener(v->{toggleMenu();return true;});
  dot.setOnTouchListener(new View.OnTouchListener(){
   int x,y;float sx,sy;boolean drag;
   public boolean onTouch(View v,MotionEvent e){
    float dx=e.getRawX()-sx,dy=e.getRawY()-sy;
    switch(e.getActionMasked()){
     case MotionEvent.ACTION_DOWN:
      sx=e.getRawX();sy=e.getRawY();x=pos.x;y=pos.y;drag=false;break;
     case MotionEvent.ACTION_MOVE:
      if(Math.hypot(dx,dy)>ViewConfiguration.get(Lens.this).getScaledTouchSlop())drag=true;
      if(drag){pos.x=x+Math.round(dx);pos.y=y+Math.round(dy);clampDot();wm.updateViewLayout(v,pos);}break;
     case MotionEvent.ACTION_UP:
      if(drag)settings().edit().putInt("x",pos.x).putInt("y",pos.y).apply();
      else if(e.getEventTime()-e.getDownTime()>=ViewConfiguration.getLongPressTimeout())v.performLongClick();
      else v.performClick();
      break;
    }
    return true;
   }
  });
  wm.addView(dot,pos);
 }
 void closeMenu(){if(menu!=null){wm.removeView(menu);menu=null;}}
 void toggleMenu(){
  if(menu!=null){closeMenu();return;}
  menu=new LinearLayout(this);menu.setOrientation(LinearLayout.VERTICAL);menu.setPadding(dp(18),dp(16),dp(18),dp(12));menu.setBackgroundColor(0xff153345);
  TextView title=new TextView(this);title.setTextColor(Color.WHITE);title.setTextSize(17);menu.addView(title);
  SeekBar slider=new SeekBar(this);slider.setMax(90);slider.setMinHeight(dp(48));menu.addView(slider);
  slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onProgressChanged(SeekBar s,int n,boolean user){
    dot.setAlpha((100-n)/100f);title.setText("悬浮球透明度  "+n+"%");
    if(user)settings().edit().putInt("opacity",100-n).apply();
   }
   public void onStartTrackingTouch(SeekBar s){}
   public void onStopTrackingTouch(SeekBar s){}
  });
  int n=100-settings().getInt("opacity",85);slider.setProgress(n);title.setText("悬浮球透明度  "+n+"%");
  Button full=new Button(this);full.setText("查看完整译文");full.setOnClickListener(v->reader());menu.addView(full);
  Button done=new Button(this);done.setText("完成");done.setOnClickListener(v->closeMenu());menu.addView(done);
  Button stop=new Button(this);stop.setText("停止翻译");stop.setOnClickListener(v->stopLens());menu.addView(stop);
  WindowManager.LayoutParams mp=params(dp(282),false);mp.height=-2;mp.gravity=Gravity.CENTER;wm.addView(menu,mp);
 }
 void reset(){shown.clear();queued=false;signature="";emptySince=0;epoch++;h.removeCallbacksAndMessages(null);if(layer!=null)layer.removeAllViews();}
 void stopLens(){closeMenu();
  reset();if(detector!=null)detector.close();detector=null;
  for(Translator tr:clients.values())tr.close();
  clients.clear();loading.clear();ready.clear();retry.clear();detected.evictAll();cache.evictAll();
  if(layer!=null)wm.removeView(layer);if(dot!=null)wm.removeView(dot);layer=null;dot=null;
 }
 public void onInterrupt(){stopLens();}
 public void onDestroy(){stopLens();if(live==this)live=null;super.onDestroy();}
 boolean queued;
 String signature="";
 long emptySince;
 void schedule(){if(queued)return;queued=true;h.postDelayed(()->{queued=false;scan();},140);}
 void empty(){
  if(signature.isEmpty())return;
  long now=SystemClock.uptimeMillis();
  if(emptySince==0)emptySince=now;
  if(now-emptySince<400)schedule();else reset();
 }
 public void onAccessibilityEvent(AccessibilityEvent e){
  if(layer==null||paused)return;
  if(getPackageName().contentEquals(String.valueOf(e.getPackageName()))){
   if(e.getEventType()==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)schedule();
   return;
  }
  schedule();
 }
 static class Item {String text;Rect r;Item(String s,Rect b){text=s;r=b;}}
 void scan(){
  AccessibilityNodeInfo root=getRootInActiveWindow();if(root==null){empty();return;}
  if(!current.equals(String.valueOf(root.getPackageName()))){closeMenu();reset();}
  current=String.valueOf(root.getPackageName());
  if(current.equals(getPackageName())||current.equals("com.android.systemui")||getSystemService(android.app.KeyguardManager.class).isKeyguardLocked()){reset();return;}
  avatars.clear();visited=0;List<Item> items=new ArrayList<>();read(root,items,0);
  items.removeIf(x->protectedText(x));
  items.sort(Comparator.comparingInt((Item x)->x.r.top).thenComparingInt(x->x.r.left));
  if(items.isEmpty()){empty();return;}
  emptySince=0;
  StringBuilder key=new StringBuilder(current).append('/').append(root.getWindowId());
  for(Item x:items)key.append('|').append(x.r.flattenToString()).append(':').append(x.text.length()).append(':').append(x.text);
  String updated=key.toString();
  if(updated.equals(signature))return;
  signature=updated;epoch++;
  layer.removeAllViews();shown.clear();
  List<Item> missing=new ArrayList<>();
  for(Item x:items){
   String translated=cache.get(x.text);
   if(translated==null)missing.add(x);else draw(x,translated);
  }
  next(missing,0,epoch);
 }
 void read(AccessibilityNodeInfo n,List<Item> out,int depth){
  if(n==null||depth>40||++visited>900||out.size()>=60||n.isPassword()||n.isEditable())return;
  if(facebook()&&n.isVisibleToUser()&&String.valueOf(n.getClassName()).contains("Image")){
   Rect z=new Rect();n.getBoundsInScreen(z);
   if(z.width()>=dp(22)&&z.width()<=dp(68)&&Math.abs(z.width()-z.height())<dp(7))avatars.add(z);
  }
  if(n.isVisibleToUser()&&n.getText()!=null){
   String s=n.getText().toString().trim();Rect r=new Rect();n.getBoundsInScreen(r);
   if(facebook()){
    String meta=(String.valueOf(n.getViewIdResourceName())+" "+n.getContentDescription()).toLowerCase(Locale.ROOT);
    if(n.isClickable()&&looksName(s)&&!phrases.containsKey(s))return;
    if(meta.matches("(?s).*(author_name|profile_name|user_name|actor_name|comment_author|view profile|查看个人主页|查看個人檔案|ดูโปรไฟล์).*")||n.isHeading()&&s.length()<45)return;
    int br=s.indexOf('\n');
    if(br>0&&br<48&&s.length()>br+1&&looksName(s.substring(0,br))){
     int lines=s.split("\n").length;r.top+=Math.min(dp(24),r.height()/Math.max(2,lines));s=s.substring(br+1).trim();
    }
   }
   String regex=switch(source){case 8->"[A-Za-zÀ-ɏḀ-ỿก-๎一-鿿ぁ-ヿ가-힣]";case 0->"[ก-๎]";case 1->"[一-鿿]";case 3->"[ぁ-ヿ一-鿿]";case 4->"[가-힣]";default->"[a-zA-ZÀ-ɏḀ-ỿ]";};
   if(s.length()<=800&&java.util.regex.Pattern.compile(regex).matcher(s).find()&&r.width()>dp(8)&&r.height()>dp(6)&&r.height()<layer.getHeight()*0.55f)
    out.add(new Item(s,r));
  }
  for(int i=0;i<n.getChildCount()&&visited<900;i++)read(n.getChild(i),out,depth+1);
 }
 void next(List<Item> list,int i,int token){
  if(token!=epoch||i>=list.size())return;
  Item item=list.get(i);String cached=cache.get(item.text);
  if(cached!=null){draw(item,cached);next(list,i+1,token);return;}
  if(target==1){
   String fixed=phrases.get(item.text);
   if(fixed==null)fixed=phrases.get(item.text.replaceFirst("[!！?？。]+$","").trim());
   if(fixed!=null){cache.put(item.text,fixed);draw(item,fixed);next(list,i+1,token);return;}
  }
  if(source!=8){translate(list,i,token,source);return;}
  Integer lang=detected.get(item.text);
  if(lang!=null){translate(list,i,token,lang);return;}
  String s=item.text;
  int direct=s.matches("(?s).*[ก-ฮ].*")?0:s.matches("(?s).*[ぁ-ヿ].*")?3:s.matches("(?s).*[가-힣].*")?4:s.matches("(?s).*[一-鿿].*")?1:-1;
  if(direct>=0){translate(list,i,token,direct);return;}
  detector.identifyLanguage(s).addOnCompleteListener(task->{
   if(token!=epoch)return;
   String code=task.isSuccessful()?task.getResult():"und";
   int a=Arrays.asList(Main.codes).indexOf(code);
   if(a<0&&s.length()<=16&&s.matches("[A-Za-z ]+")&&("und".equals(code)||s.length()<5))a=2;
   detected.put(s,a);translate(list,i,token,a);
  });
 }
 void translate(List<Item> list,int i,int token,int a){
  if(a<0||a==target||retry.getOrDefault(a,0L)>SystemClock.elapsedRealtime()){next(list,i+1,token);return;}
  Translator tr=clients.computeIfAbsent(a,k->Main.client(k,target));
  if(!ready.contains(a)){
   if(loading.add(a)){
    dot.setText("载");
    tr.downloadModelIfNeeded().addOnCompleteListener(t->{
     if(clients.get(a)!=tr)return;
     loading.remove(a);
     if(t.isSuccessful()){ready.add(a);signature="refresh";}
     else {retry.put(a,SystemClock.elapsedRealtime()+30000L);h.postDelayed(()->{if(!paused&&clients.get(a)==tr){signature="retry";schedule();}},30500L);Toast.makeText(this,Main.names[a]+"语言包下载失败，请检查网络后重新启动翻译",Toast.LENGTH_LONG).show();}
     if(!paused){dot.setText(loading.isEmpty()?"译":"载");schedule();}
    });
   }
   next(list,i+1,token);return;
  }
  Item item=list.get(i);
  String prefix="";
  if(facebook()&&item.text.startsWith("@")&&item.text.contains(" "))prefix=item.text.substring(0,item.text.indexOf(' ')+1);
  final String saved=prefix;
  tr.translate(item.text.substring(saved.length())).addOnCompleteListener(t->{
   if(token!=epoch)return;
   if(t.isSuccessful()){String s=saved+t.getResult();cache.put(item.text,s);draw(item,s);}
   next(list,i+1,token);
  });
 }

 final List<Rect> avatars=new ArrayList<>();
 final Set<String> keep=new HashSet<>();
 final Map<String,String> phrases=new HashMap<>();
 final Map<Item,String> shown=new LinkedHashMap<>();
 boolean protect;
 void loadRules(){
  protect=settings().getBoolean("protect",true);
  keep.clear();phrases.clear();
  for(String x:settings().getString("keep","").split("\n"))if(!x.trim().isEmpty())keep.add(x.trim().toLowerCase(Locale.ROOT));
  String common="สนใจ=感兴趣\nสนใจค่ะ=我有兴趣\nสนใจครับ=我有兴趣\nตามค่ะ=我也想知道\nตามครับ=我也想知道\nขอรายละเอียดครับ=请发一下详细信息\nขอรายละเอียดค่ะ=请发一下详细信息\nขอราคาค่ะ=请问多少钱？\nขอราคาครับ=请问多少钱？\nราคาเท่าไหร่=多少钱？\nยังอยู่ไหม=还在吗？\nยังว่างไหม=还有空位吗？\nขายแล้ว=已售出\nส่งฟรี=免运费\nเก็บเงินปลายทาง=货到付款\nทักแชทได้เลย=可以直接私信我\nทักไปแล้วค่ะ=已给你发私信了\nทักไปแล้วครับ=已给你发私信了\nขอบคุณค่ะ=谢谢\nขอบคุณครับ=谢谢\nไม่เป็นไร=没关系\nถูกใจ=赞\nตอบกลับ=回复\nแชร์=分享\nดูคำแปล=查看翻译\nแสดงความคิดเห็น=发表评论\nดูความคิดเห็นเพิ่มเติม=查看更多评论\nLike=赞\nReply=回复\nShare=分享\nSee translation=查看翻译";
  for(String x:(common+"\n"+settings().getString("words","")).split("\n")){
   int k=x.indexOf('=');if(k>0&&k<x.length()-1)phrases.put(x.substring(0,k).trim(),x.substring(k+1).trim());
  }
 }
 boolean facebook(){return protect&&current.startsWith("com.facebook.");}
 boolean looksName(String s){
  return s.matches("[A-Z][a-zA-Z.'’-]+(?: +[A-Z][a-zA-Z.'’-]+){1,4}")||
   s.matches("[ก-๎]{2,18}(?: +[ก-๎]{2,20}){1,2}")&&!s.matches(".*(ครับ|ค่ะ|ไหม|ราคา|ขอบคุณ|สนใจ).*");
 }
 boolean protectedText(Item x){
  String s=x.text;
  if(keep.contains(s.toLowerCase(Locale.ROOT)))return true;
  if(!facebook())return false;
  if((s.startsWith("@")&&!s.contains(" "))||s.startsWith("http"))return true;
  if(phrases.containsKey(s))return false;
  if(looksName(s)&&!s.matches(".*[ก-๎].*"))return true;
  if(s.length()<38&&!s.matches(".*[!?。？！].*"))
   for(Rect v:avatars)if(x.r.left>=v.right-dp(3)&&x.r.left-v.right<dp(36)&&Math.abs(x.r.top-v.top)<dp(12))return true;
  return false;
 }
 void reader(){
  menu.removeAllViews();
  ScrollView scroll=new ScrollView(this);LinearLayout lines=new LinearLayout(this);lines.setOrientation(LinearLayout.VERTICAL);scroll.addView(lines);
  ArrayList<Item> sorted=new ArrayList<>(shown.keySet());sorted.sort(Comparator.comparingInt(x->x.r.top));
  if(sorted.isEmpty()){TextView none=new TextView(this);none.setText("当前没有译文");none.setTextColor(Color.WHITE);lines.addView(none);}
  for(Item x:sorted){
   TextView src=new TextView(this);src.setText(x.text);src.setTextSize(14);src.setTextColor(0xffa7cbce);lines.addView(src);
   TextView dst=new TextView(this);dst.setText(shown.get(x));dst.setTextSize(18);dst.setTextColor(Color.WHITE);dst.setLineSpacing(dp(3),1);dst.setPadding(0,dp(3),0,dp(16));lines.addView(dst);
  }
  menu.addView(scroll,-1,Math.min(dp(430),wm.getCurrentWindowMetrics().getBounds().height()/2));
  Button back=new Button(this);back.setText("关闭");back.setOnClickListener(v->closeMenu());menu.addView(back);
 }
 void draw(Item item,String s){
  if(s.isEmpty()||s.equals(item.text))return;
  Rect r=new Rect(item.r);int[] xy=new int[2];layer.getLocationOnScreen(xy);r.offset(-xy[0],-xy[1]);
  if(!r.intersect(0,0,layer.getWidth(),layer.getHeight()))return;
  for(Item prev:shown.keySet()){
   Rect common=new Rect(prev.r);
   if(common.intersect(item.r)&&common.width()*common.height()>0.55*Math.min(prev.r.width()*prev.r.height(),item.r.width()*item.r.height()))return;
  }
  shown.put(item,s);
  if(r.width()<dp(16)||r.height()<dp(12))return;
  TextView text=new TextView(this);text.setTextColor(0xff142b38);
  android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();bg.setColor(0xfff6f9fa);bg.setCornerRadius(dp(4));text.setBackground(bg);
  boolean compact=r.width()<dp(90)&&s.length()<=8;
  text.setGravity((compact?Gravity.CENTER_HORIZONTAL:Gravity.START)|Gravity.CENTER_VERTICAL);
  text.setIncludeFontPadding(false);text.setPadding(dp(2),0,dp(2),0);
  int width=Math.max(1,r.width()-dp(4));
  for(int sp=16;sp>=11;sp--){
   text.setTextSize(sp);
   android.text.StaticLayout layout=android.text.StaticLayout.Builder.obtain(s,0,s.length(),text.getPaint(),width).setIncludePad(false).build();
   if(layout.getHeight()<=r.height()||sp==11){
    int n=layout.getLineCount();while(n>1&&layout.getLineBottom(n-1)>r.height())n--;
    text.setMaxLines(n);break;
   }
  }
  text.setEllipsize(android.text.TextUtils.TruncateAt.END);text.setText(s);
  FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(r.width(),r.height(),Gravity.LEFT|Gravity.TOP);p.leftMargin=r.left;p.topMargin=r.top;layer.addView(text,p);
 }
}