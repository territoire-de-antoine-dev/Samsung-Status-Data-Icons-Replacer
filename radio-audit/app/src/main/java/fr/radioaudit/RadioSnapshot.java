package fr.radioaudit;

import java.util.regex.*;

/** Strict whitelist parser: never returns arbitrary input, cell IDs, logs or subscription IDs. */
final class RadioSnapshot {
    private static final Pattern PHONE=Pattern.compile("^Phone Id\\s*=\\s*([0-9]{1,2})$");
    private static final Pattern NUMBER=Pattern.compile("-?[0-9]{1,19}");
    private static final Pattern RECORD=Pattern.compile("\\{([^{}]{1,4096})\\}");
    private static String field(String record,String name,String allowed){
        Matcher m=Pattern.compile("(?:^|,)\\s*"+Pattern.quote(name)+"\\s*=\\s*("+allowed+")(?=\\s*(?:,|$))").matcher(record);
        return m.find()?m.group(1):"?";
    }
    static String parse(String raw){
        StringBuilder out=new StringBuilder();boolean seen=false;int count=0;
        for(String line:raw.split("\\r?\\n")){
            line=line.trim();
            Matcher phone=PHONE.matcher(line);
            if(phone.matches()){out.append("\nModem logique ").append(phone.group(1)).append(" :\n");continue;}
            if(line.startsWith("mAllowedNetworkTypeReason=")||line.startsWith("mAllowedNetworkTypeValue=")){
                int eq=line.indexOf('=');String v=line.substring(eq+1).trim();
                if(!NUMBER.matcher(v).matches())continue;
                try{
                    long n=Long.parseLong(v);seen=true;
                    if(line.startsWith("mAllowedNetworkTypeReason="))out.append("Dernier motif de masque signalé : ").append(n).append("\n");
                    else out.append("Dernière valeur de masque signalée : ").append(n==-1?"non initialisée":Long.toString(n)).append("\n");
                }catch(NumberFormatException ignored){}
            }else if(line.startsWith("mPhysicalChannelConfigs=")){
                seen=true;int nr=0;int channels=0;
                Matcher record=RECORD.matcher(line);
                while(record.find()&&count<64){
                    String r=record.group(1);
                    String rat=field(r,"mNetworkType","NR|LTE|LTE_CA|UNKNOWN|[0-9]{1,2}");
                    String status=field(r,"mConnectionStatus","PrimaryServing|SecondaryServing|Unknown|PRIMARY_SERVING|SECONDARY_SERVING|UNKNOWN|[0-9]{1,3}");
                    String band=field(r,"mBand","-?[0-9]{1,4}");
                    String bw=field(r,"mCellBandwidthDownlinkKhz","-?[0-9]{1,10}");
                    if("?".equals(rat))continue;
                    channels++;count++;
                    if(("NR".equals(rat)||"20".equals(rat))&&("PrimaryServing".equals(status)||"SecondaryServing".equals(status)||"PRIMARY_SERVING".equals(status)||"SECONDARY_SERVING".equals(status)||"1".equals(status)||"2".equals(status)))nr++;
                    out.append("Porteuse : RAT=").append(rat).append(" | bande=").append(band).append(" | état=").append(status).append(" | DL kHz=").append(bw).append("\n");
                }
                if(channels==0)out.append("Aucune porteuse décodable dans ce cache.\n");
                else out.append("NR servantes identifiées : ").append(nr).append(nr>=2?" (indice de NR-CA)":" (NR-CA non confirmée)").append("\n");
            }else if(line.startsWith("CSC ")){
                // CSC/OMC properties are limited to short alphanumeric region codes.
                Matcher c=Pattern.compile("^CSC (ro\\.csc\\.sales_code|ro\\.boot\\.sales_code|ro\\.csc\\.countryiso_code)=([A-Za-z0-9_-]{1,12})$").matcher(line);
                if(c.matches()){seen=true;out.append(c.group(1)).append(" : ").append(c.group(2)).append("\n");}
            }
        }
        if(!seen)return "Aucun champ reconnu : cache inaccessible ou format Samsung différent.";
        return out.append("\nCache Android, non table de capacités modem. Dernier masque notifié ≠ intersection de tous les masques. Ne pas additionner les porteuses de modems distincts.").toString();
    }
}
