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
public class Lens extends AccessibilityService {
 static Lens live;
 Translator tr;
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
  stopLens();tr=Main.client(a,b);source=a;paused=false;
  layer=new FrameLayout(this);wm.addView(layer,params(-1,true));
  dot=new TextView(this);dot.setText("译");dot.setGravity(Gravity.CENTER);dot.setTextSize(17);dot.setTextColor(Color.WHITE);
  android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();bg.setShape(1);bg.setColor(0xee006961);dot.setBackground(bg);
  dot.setOnClickListener(v->{paused=!paused;dot.setText(paused?"续":"译");reset();if(!paused)schedule();});
  dot.setOnLongClickListener(v->{stopLens();return true;});
  wm.addView(dot,params(dp(44),false));schedule();
 }
 void reset(){epoch++;h.removeCallbacksAndMessages(null);if(layer!=null)layer.removeAllViews();}
 void stopLens(){
  reset();if(tr!=null)tr.close();tr=null;cache.evictAll();
  if(layer!=null)wm.removeView(layer);if(dot!=null)wm.removeView(dot);layer=null;dot=null;
 }
 public void onInterrupt(){stopLens();}
 public void onDestroy(){stopLens();if(live==this)live=null;super.onDestroy();}
 void schedule(){reset();h.postDelayed(this::scan,260);}
 public void onAccessibilityEvent(AccessibilityEvent e){
  if(tr==null||paused||getPackageName().contentEquals(String.valueOf(e.getPackageName())))return;
  schedule();
 }
 static class Item {String text;Rect r;Item(String s,Rect b){text=s;r=b;}}
 void scan(){
  AccessibilityNodeInfo root=getRootInActiveWindow();if(root==null)return;
  current=String.valueOf(root.getPackageName());
  if(current.equals(getPackageName())||current.equals("com.android.systemui")||getSystemService(android.app.KeyguardManager.class).isKeyguardLocked())return;
  visited=0;List<Item> items=new ArrayList<>();read(root,items,0);next(items,0,epoch);
 }
 void read(AccessibilityNodeInfo n,List<Item> out,int depth){
  if(n==null||depth>40||++visited>900||out.size()>=60||n.isPassword()||n.isEditable())return;
  if(n.isVisibleToUser()&&n.getText()!=null){
   String s=n.getText().toString().trim();Rect r=new Rect();n.getBoundsInScreen(r);
   String regex=switch(source){case 0->"[ก-๎]";case 1->"[一-鿿]";case 3->"[ぁ-ヿ一-鿿]";case 4->"[가-힣]";default->"[a-zA-ZÀ-ỹ]";};
   if(s.length()<=800&&java.util.regex.Pattern.compile(regex).matcher(s).find()&&r.width()>dp(8)&&r.height()>dp(6)&&r.height()<layer.getHeight()*0.55f)
    out.add(new Item(s,r));
  }
  for(int i=0;i<n.getChildCount()&&visited<900;i++)read(n.getChild(i),out,depth+1);
 }
 void next(List<Item> list,int i,int token){
  if(token!=epoch||i>=list.size())return;
  Item item=list.get(i);String cached=cache.get(item.text);
  if(cached!=null){draw(item,cached);next(list,i+1,token);return;}
  tr.translate(item.text).addOnCompleteListener(t->{
   if(token!=epoch)return;
   if(t.isSuccessful()){String s=t.getResult();cache.put(item.text,s);draw(item,s);}
   next(list,i+1,token);
  });
 }
 void draw(Item item,String s){
  if(s.isEmpty()||s.equals(item.text))return;
  Rect r=new Rect(item.r);int[] xy=new int[2];layer.getLocationOnScreen(xy);r.offset(-xy[0],-xy[1]);
  if(!r.intersect(0,0,layer.getWidth(),layer.getHeight()))return;
  TextView text=new TextView(this);text.setText(s);text.setGravity(Gravity.CENTER);text.setTextColor(0xff102c38);text.setBackgroundColor(0xfff0fffa);
  text.setIncludeFontPadding(false);text.setAutoSizeTextTypeUniformWithConfiguration(7,18,1,android.util.TypedValue.COMPLEX_UNIT_SP);
  FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(r.width(),r.height(),Gravity.LEFT|Gravity.TOP);p.leftMargin=r.left;p.topMargin=r.top;layer.addView(text,p);
 }
}
