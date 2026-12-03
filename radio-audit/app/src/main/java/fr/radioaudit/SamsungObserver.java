package fr.radioaudit;

import android.accessibilityservice.AccessibilityService;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayDeque;

/** Optional local UI observer. No RIL calls, gestures, screenshots, polling or network. */
public final class SamsungObserver extends AccessibilityService {
    private static final String RIL="com.sec.android.RilServiceModeApp";
    private static final String SERVICE="com.sec.android.app.servicemodeapp";
    private final Handler handler=new Handler(Looper.getMainLooper());
    private boolean scheduled;
    private long lastRead;
    private final Runnable read=()->{
        scheduled=false;
        if(!SamsungSession.active(this))return;
        lastRead=SystemClock.elapsedRealtime();
        snapshot();
    };
    private static boolean allowed(CharSequence p){
        return p!=null&&(RIL.contentEquals(p)||SERVICE.contentEquals(p));
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent e){
        if(e==null||!SamsungSession.active(this)||!allowed(e.getPackageName()))return;
        SamsungSession.seen(this);
        if(!scheduled){
            scheduled=true;
            handler.postDelayed(read,Math.max(250L,1000L-(SystemClock.elapsedRealtime()-lastRead)));
        }
    }
    private void snapshot(){
        AccessibilityNodeInfo root=getRootInActiveWindow();
        if(root==null)return;
        if(!allowed(root.getPackageName())){root.recycle();return;}
        ArrayDeque<AccessibilityNodeInfo> q=new ArrayDeque<>();q.add(root);
        StringBuilder text=new StringBuilder();
        int nodes=0;
        try{
            while(!q.isEmpty()&&nodes++<256&&text.length()<32000){
                AccessibilityNodeInfo n=q.removeFirst();
                try{
                    if(!allowed(n.getPackageName()))continue;
                    CharSequence t=n.getText();
                    if(t!=null&&t.length()<=4096&&text.length()+t.length()<32000)text.append(t).append('\n');
                    for(int i=0;i<n.getChildCount()&&q.size()<256;i++){
                        AccessibilityNodeInfo child=n.getChild(i);if(child!=null)q.add(child);
                    }
                }finally{n.recycle();}
            }
            String parsed=SamsungDisplayParser.parse(text.toString());
            if(!parsed.isEmpty())SamsungSession.record(this,parsed);
        }catch(RuntimeException ignored){
            // Do not export raw nodes or exception messages.
        }finally{while(!q.isEmpty())q.removeFirst().recycle();}
    }
    @Override public void onInterrupt(){handler.removeCallbacks(read);scheduled=false;}
    @Override public void onDestroy(){onInterrupt();super.onDestroy();}
}
