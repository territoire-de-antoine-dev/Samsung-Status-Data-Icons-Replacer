package fr.radioaudit;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import java.util.Locale;

final class SamsungSession {
    private static final long DURATION=180000L;
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("samsung_observation",Context.MODE_PRIVATE);}
    static void arm(Context c){
        prefs(c).edit().clear().putBoolean("armed",true).putLong("start",SystemClock.elapsedRealtime()).apply();
    }
    static boolean active(Context c){
        SharedPreferences p=prefs(c);long age=SystemClock.elapsedRealtime()-p.getLong("start",-DURATION-1);
        return p.getBoolean("armed",false)&&age>=0&&age<DURATION;
    }
    static void stop(Context c){prefs(c).edit().putBoolean("armed",false).apply();}
    static void record(Context c,String report){
        if(!active(c)||report.isEmpty())return;
        SharedPreferences p=prefs(c);
        p.edit().putString("report",report).putLong("last",SystemClock.elapsedRealtime())
            .putInt("count",p.getInt("count",0)+1).apply();
    }
    static void seen(Context c){if(active(c))prefs(c).edit().putInt("events",prefs(c).getInt("events",0)+1).apply();}
    static String summary(Context c){
        SharedPreferences p=prefs(c);
        String result=p.getString("report","");
        String state=active(c)?"Observation armée (maximum 3 min)":"Observation arrêtée ou expirée";
        String header=state+"\nÉvénements ServiceMode reçus : "+p.getInt("events",0)
            +"\nRelevés reconnus : "+p.getInt("count",0)+"\n";
        if(result.isEmpty())return header+"Aucun champ radio reconnu. Les données de l’écran peuvent être inaccessibles à Android.";
        long age=SystemClock.elapsedRealtime()-p.getLong("last",-1);
        String ageText=age<0?"inconnu (redémarrage)":String.format(Locale.ROOT,"%.1f s",age/1000.0);
        return header+"Âge depuis dernière lecture de l’écran : "+ageText
            +"\nInstantané écran uniquement, jamais une garantie d'état radio actuel.\n"+result;
    }
}
