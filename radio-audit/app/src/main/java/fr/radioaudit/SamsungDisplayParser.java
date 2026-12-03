package fr.radioaudit;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Only explicitly labeled, non-identifying display fields are exported. */
final class SamsungDisplayParser {
    private static final Pattern BAND=Pattern.compile("^NR[_ ]BAND\\s*[:=]\\s*(n[0-9]{1,3}(?:\\s*[,/+ ]\\s*n[0-9]{1,3}){0,7})\\s*$",Pattern.CASE_INSENSITIVE);
    private static final Pattern CHANNEL=Pattern.compile("^NR[_ ]ARFCN\\s*[:=]\\s*([0-9]{1,7})\\s*$",Pattern.CASE_INSENSITIVE);
    private static final Pattern BW=Pattern.compile("^NR[_ ]BW\\s*[:=]\\s*([0-9]{1,3})(?:\\s*MHz)?\\s*$",Pattern.CASE_INSENSITIVE);
    private static final Pattern LTE=Pattern.compile("^LTE RRC\\s*:\\s*(CONN|IDLE)\\s+BAND\\s*:\\s*([0-9]{1,3})\\s+BW\\s*:\\s*([0-9]{1,3})\\s*$",Pattern.CASE_INSENSITIVE);
    private static final Pattern STATUS=Pattern.compile("^NR[_ ]SB Status\\s*:\\s*(LTE\\+NR|NR|LTE)\\s*$",Pattern.CASE_INSENSITIVE);
    private static final Pattern DC=Pattern.compile("^(?:DC[-_ ]?HSDPA|DC[-_ ]?HSPA\\+?|DUAL[-_ ]CARRIER)\\s*[:=]\\s*(ACTIVE|INACTIVE|ON|OFF|TRUE|FALSE|YES|NO|ENABLED|DISABLED)\\s*$",Pattern.CASE_INSENSITIVE);
    private static final Pattern CA=Pattern.compile("^(LTE|NR)[_ ](?:CA|CA STATUS|CA STATE)\\s*[:=]\\s*(ACTIVE|INACTIVE|ON|OFF|TRUE|FALSE|YES|NO|ENABLED|DISABLED)\\s*$",Pattern.CASE_INSENSITIVE);
    private static final Pattern COUNT=Pattern.compile("^(LTE|NR)[_ ](?:CC COUNT|NUM CC|NUM_CC)\\s*[:=]\\s*([1-9]|1[0-6])\\s*$",Pattern.CASE_INSENSITIVE);
    private static void put(Map<String,String> m,String k,String v){
        String previous=m.get(k);
        if(previous==null)m.put(k,v);
        else if(!previous.equals(v))m.put(k,"AMBIGU");
    }
    private static boolean range(String v,int lo,int hi){
        try{int n=Integer.parseInt(v);return n>=lo&&n<=hi;}catch(NumberFormatException e){return false;}
    }
    static String parse(String raw){
        Map<String,String> fields=new LinkedHashMap<>();
        if(raw==null||raw.length()>65536)return "";
        for(String line:raw.split("\\r?\\n")){
            String s=line.trim();if(s.length()>180)continue;
            Matcher m=BAND.matcher(s);
            if(m.matches()){put(fields,"Bande(s) NR",m.group(1).toLowerCase(Locale.ROOT).replaceAll("\\s+"," "));continue;}
            m=CHANNEL.matcher(s);
            if(m.matches()&&range(m.group(1),1,3279165)){put(fields,"NR-ARFCN",m.group(1));continue;}
            m=BW.matcher(s);
            if(m.matches()&&range(m.group(1),1,400)){put(fields,"NR BW (MHz affichés)",m.group(1));continue;}
            m=LTE.matcher(s);
            if(m.matches()&&range(m.group(2),1,256)&&range(m.group(3),1,100)){
                put(fields,"LTE RRC",m.group(1).toUpperCase(Locale.ROOT));
                put(fields,"Bande LTE",m.group(2));put(fields,"LTE BW (MHz affichés)",m.group(3));continue;
            }
            m=STATUS.matcher(s);
            if(m.matches()){put(fields,"NR SB Status",m.group(1).toUpperCase(Locale.ROOT));continue;}
            m=DC.matcher(s);
            if(m.matches()){put(fields,"DC-HSPA (libellé affiché)",m.group(1).toUpperCase(Locale.ROOT));continue;}
            m=CA.matcher(s);
            if(m.matches()){put(fields,m.group(1).toUpperCase(Locale.ROOT)+" CA (libellé affiché)",m.group(2).toUpperCase(Locale.ROOT));continue;}
            m=COUNT.matcher(s);
            if(m.matches())put(fields,m.group(1).toUpperCase(Locale.ROOT)+" CC (compte affiché)",m.group(2));
        }
        if(fields.isEmpty())return "";
        StringBuilder out=new StringBuilder();
        for(Map.Entry<String,String> e:fields.entrySet())out.append(e.getKey()).append(" : ").append(e.getValue()).append('\n');
        String band=fields.get("Bande(s) NR"),channel=fields.get("NR-ARFCN");
        if("n28".equals(band))out.append("Bande affichée : n28. Ne prouve pas l'absence d'autres porteuses.\n");
        else if("n78".equals(band))out.append("Bande affichée : n78. Ne prouve pas une agrégation NR.\n");
        else if(band==null&&channel!=null&&range(channel,1,3279165)){
            int a=Integer.parseInt(channel);
            if(a>=151600&&a<=160600)out.append("Canal compatible avec la plage n28 (bande non confirmée).\n");
            else if(a>=620000&&a<=653333)out.append("Canal compatible avec n78/n77 (bande non confirmée).\n");
        }
        if(!fields.containsKey("DC-HSPA (libellé affiché)"))out.append("DC-HSPA : aucun indicateur explicite reconnu.\n");
        return out.toString();
    }
}
