package fr.radioaudit;

import java.io.*;
import java.util.concurrent.*;
import java.nio.charset.StandardCharsets;

/** Fixed, read-only commands. No user supplied shell arguments. No writes or system hooks. */
final class RootAudit {
    private static final String COMMAND=
        "dumpsys -t 8 telephony.registry 2>/dev/null | grep -E '^[[:space:]]*(Phone Id[[:space:]]*=|mAllowedNetworkTypeReason=|mAllowedNetworkTypeValue=|mPhysicalChannelConfigs=)' ; "+
        "for p in ro.csc.sales_code ro.boot.sales_code ro.csc.countryiso_code; do printf 'CSC %s=' \"$p\"; getprop \"$p\"; done";
    static String run(){
        Process proc=null;
        FutureTask<String> reader=null;
        try{
            proc=new ProcessBuilder("su","-c",COMMAND).redirectErrorStream(true).start();
            final Process child=proc;
            reader=new FutureTask<>(()->{
                ByteArrayOutputStream data=new ByteArrayOutputStream();
                try(InputStream in=child.getInputStream()){
                    byte[] buf=new byte[4096];int n;
                    while((n=in.read(buf))!=-1){
                        if(data.size()+n>262144)throw new IOException("limit");
                        data.write(buf,0,n);
                    }
                }
                return RadioSnapshot.parse(new String(data.toByteArray(),StandardCharsets.UTF_8));
            });
            Thread t=new Thread(reader,"radio-read");t.setDaemon(true);t.start();
            if(!proc.waitFor(25,TimeUnit.SECONDS))return "Délai dépassé (autorisation KernelSU ou service indisponible).";
            if(proc.exitValue()!=0)return "Lecture root refusée ou indisponible.";
            return reader.get(3,TimeUnit.SECONDS);
        }catch(Exception e){return "Lecture root indisponible : "+e.getClass().getSimpleName();}
        finally{if(proc!=null)proc.destroy();if(reader!=null&&!reader.isDone())reader.cancel(true);}
    }
}
