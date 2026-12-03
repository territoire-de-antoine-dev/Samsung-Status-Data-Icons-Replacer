package fr.radioaudit;
import android.Manifest;
import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.telephony.*;
import android.widget.*;
import java.util.Arrays;

public final class MainActivity extends Activity {
    private TextView report;
    private TextView samsungReport;
    private Button rootButton;
    private String rootReport="Non lancé (facultatif)";
    private boolean rootBusy;
    private TelephonyManager tm;
    private DisplayListener listener;
    private TelephonyDisplayInfo display;
    private boolean running;
    private PhysicalListener physicalListener;
    private boolean physicalRunning;
    private String physicalReport="Non reçu";
    private final Handler handler=new Handler(Looper.getMainLooper());
    private boolean auditing;
    private final Runnable tick=new Runnable(){public void run(){if(auditing){refresh();handler.postDelayed(this,3000);}}};
    private int sub=-1;
    private static final String[] KEYS={
        CarrierConfigManager.KEY_CARRIER_NR_AVAILABILITIES_INT_ARRAY,
        CarrierConfigManager.KEY_CARRIER_CONFIG_APPLIED_BOOL,
        CarrierConfigManager.KEY_CARRIER_CONFIG_VERSION_STRING
    };
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        LinearLayout layout=new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int pad=(int)(18*getResources().getDisplayMetrics().density);
        layout.setPadding(pad,pad,pad,pad);
        TextView title=new TextView(this);title.setText("Free Mobile — Radio Audit 4.0");title.setTextSize(25);layout.addView(title);
        TextView note=new TextView(this);note.setText("Lecture seule. Root facultatif, aucun changement de réseau. Le rapport ne contient ni IMEI, ni IMSI, ni numéro de téléphone, ni identifiant de cellule.");layout.addView(note);
        Button run=new Button(this);run.setText("Diagnostiquer");layout.addView(run);
        Button bands=new Button(this);bands.setText("Autoriser les bandes (facultatif)");layout.addView(bands);
        rootButton=new Button(this);rootButton.setText("Diagnostic KernelSU (lecture seule)");layout.addView(rootButton);
        rootButton.setOnClickListener(v->new android.app.AlertDialog.Builder(this).setTitle("Lecture root facultative").setMessage("Lire uniquement le cache radio et les codes CSC. Aucun réglage modifié. Ne pas accorder si vous ne faites pas confiance à cette application.").setNegativeButton("Annuler",null).setPositiveButton("Lire",(d,which)->startRoot()).show());
        TextView samsungTitle=new TextView(this);samsungTitle.setText("Samsung Edition — observation de ServiceMode");samsungTitle.setTextSize(20);layout.addView(samsungTitle);
        TextView samsungNote=new TextView(this);samsungNote.setText("Facultatif : Android demande une permission d’accessibilité sensible. Le service est limité aux deux applications ServiceMode Samsung et ne lit que pendant une session de trois minutes. Il ne voit pas un flux modem en arrière-plan. Vous pouvez le désactiver dans les paramètres après le test.");layout.addView(samsungNote);
        Button access=new Button(this);access.setText("Ouvrir les paramètres d’accessibilité");layout.addView(access);
        access.setOnClickListener(v->startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        Button arm=new Button(this);arm.setText("Démarrer une observation (3 min)");layout.addView(arm);
        arm.setOnClickListener(v->new android.app.AlertDialog.Builder(this).setTitle("Observer ServiceMode").setMessage("Ouvrez ensuite ServiceMode vous-même, sur l’écran des mesures radio. Revenez ici pour terminer. Aucun autre écran ne sera lu par ce service.").setNegativeButton("Annuler",null).setPositiveButton("Démarrer",(d,which)->{SamsungSession.arm(this);updateSamsung();}).show());
        Button stop=new Button(this);stop.setText("Terminer et afficher le relevé");layout.addView(stop);
        stop.setOnClickListener(v->{SamsungSession.stop(this);updateSamsung();});
        Button clear=new Button(this);clear.setText("Effacer le relevé Samsung");layout.addView(clear);
        clear.setOnClickListener(v->{SamsungSession.prefs(this).edit().clear().apply();updateSamsung();});
        samsungReport=new TextView(this);samsungReport.setTextIsSelectable(true);layout.addView(samsungReport);
        updateSamsung();
        Button copy=new Button(this);copy.setText("Copier le rapport");layout.addView(copy);
        report=new TextView(this);report.setTextIsSelectable(true);report.setText("Appuyez sur Diagnostiquer.");layout.addView(report);
        ScrollView scroll=new ScrollView(this);scroll.addView(layout);setContentView(scroll);
        run.setOnClickListener(v->startAudit());
        bands.setOnClickListener(v->requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},2));
        copy.setOnClickListener(v->{ClipboardManager cb=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);cb.setPrimaryClip(ClipData.newPlainText("Radio audit",report.getText()+"\n\n=== SAMSUNG SERVICEMODE ===\n"+SamsungSession.summary(this)));Toast.makeText(this,"Rapport copié",Toast.LENGTH_SHORT).show();});
    }
    private void updateSamsung(){if(samsungReport!=null)samsungReport.setText(SamsungSession.summary(this));}
    @Override public void onResume(){super.onResume();updateSamsung();}
    private void startRoot(){
        if(rootBusy)return;
        if(tm==null){
            startAudit();
            if(tm==null)return;
        }
        rootBusy=true;rootButton.setEnabled(false);rootReport="Lecture en cours…";refresh();
        new Thread(()->{
            String result=RootAudit.run();
            final String output="Instantané : "+new java.text.SimpleDateFormat("HH:mm:ss",java.util.Locale.ROOT).format(new java.util.Date())+"\n"+result;
            runOnUiThread(()->{
                if(isDestroyed())return;
                rootBusy=false;rootButton.setEnabled(true);rootReport=output;refresh();
            });
        },"root-audit").start();
    }
    private void startAudit(){
        if(checkSelfPermission(Manifest.permission.READ_PHONE_STATE)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.READ_PHONE_STATE},1);return;
        }
        stopListener();display=null;physicalReport="En attente de callback";
        sub=SubscriptionManager.getActiveDataSubscriptionId();
        if(!SubscriptionManager.isValidSubscriptionId(sub)){report.setText("Aucune SIM de données active.");return;}
        tm=getSystemService(TelephonyManager.class).createForSubscriptionId(sub);
        listener=new DisplayListener();
        try{tm.registerTelephonyCallback(getMainExecutor(),listener);running=true;}catch(RuntimeException ignored){}
        physicalListener=new PhysicalListener();
        try{tm.registerTelephonyCallback(getMainExecutor(),physicalListener);physicalRunning=true;}
        catch(SecurityException e){physicalReport="Accès privilégié refusé par Android (NR-CA indéterminée)";}
        catch(RuntimeException e){physicalReport="Indisponible : "+e.getClass().getSimpleName();}
        auditing=true;handler.post(tick);
    }
    private final class PhysicalListener extends TelephonyCallback implements TelephonyCallback.PhysicalChannelConfigListener {
        @Override public void onPhysicalChannelConfigChanged(java.util.List<PhysicalChannelConfig> configs){
            StringBuilder out=new StringBuilder();int nr=0;
            if(configs!=null)for(PhysicalChannelConfig c:configs){
                int status=c.getConnectionStatus();
                boolean serving=status==PhysicalChannelConfig.CONNECTION_PRIMARY_SERVING||status==PhysicalChannelConfig.CONNECTION_SECONDARY_SERVING;
                if(serving&&c.getNetworkType()==TelephonyManager.NETWORK_TYPE_NR)nr++;
                out.append(rat(c.getNetworkType())).append(" | bande ").append(c.getBand()).append(" | état ").append(status).append(" | DL ").append(bandwidth(c.getCellBandwidthDownlinkKhz())).append("\n");
            }
            out.append("Porteuses NR servantes rapportées : ").append(nr).append("\n");
            if(nr>=2)out.append("Plusieurs porteuses NR servantes rapportées : indice de NR-CA, à corroborer.\n");
            else out.append("NR-CA non confirmée par ce relevé.\n");
            physicalReport=out.toString();if(auditing)refresh();
        }
    }
    private static String bandwidth(int khz){return khz<=0||khz==Integer.MAX_VALUE?"inconnue":String.format(java.util.Locale.ROOT,"%.1f MHz",khz/1000.0);}
    private final class DisplayListener extends TelephonyCallback implements TelephonyCallback.DisplayInfoListener{
        @Override public void onDisplayInfoChanged(TelephonyDisplayInfo info){display=info;refresh();}
    }
    private void stopListener(){auditing=false;handler.removeCallbacks(tick);if(running&&tm!=null&&listener!=null){try{tm.unregisterTelephonyCallback(listener);}catch(RuntimeException ignored){}}running=false;if(physicalRunning&&tm!=null&&physicalListener!=null){try{tm.unregisterTelephonyCallback(physicalListener);}catch(RuntimeException ignored){}}physicalRunning=false;}
    @Override public void onStop(){stopListener();super.onStop();}
    @Override public void onDestroy(){stopListener();super.onDestroy();}
    @Override public void onRequestPermissionsResult(int code,String[] p,int[] grants){super.onRequestPermissionsResult(code,p,grants);if(code==1&&(grants.length==0||grants[0]!=PackageManager.PERMISSION_GRANTED)){report.setText("Permission téléphone refusée. Aucun diagnostic lancé.");return;}startAudit();}
    private static String rat(int n){return n==TelephonyManager.NETWORK_TYPE_NR?"NR (5G)":n==TelephonyManager.NETWORK_TYPE_LTE?"LTE (4G)":"Type Android "+n;}
    private void appendNetworkDetails(StringBuilder b){
        b.append("\n=== MODEM ET POLITIQUE RADIO ===\n");
        try{b.append("Baseband : ").append(Build.getRadioVersion()).append("\n");}catch(RuntimeException e){b.append("Baseband indisponible\n");}
        try{b.append("Carrier ID Android : ").append(tm.getSimCarrierId()).append("\n");b.append("Nom du profil : ").append(tm.getSimCarrierIdName()).append("\n");}catch(RuntimeException e){b.append("Profil Android indisponible\n");}
        if(Build.VERSION.SDK_INT>=33){
            int[] reasons={TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_USER,TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_CARRIER};
            String[] labels={"Utilisateur","Opérateur"};
            for(int i=0;i<reasons.length;i++){
                b.append(labels[i]).append(" : ");
                try{long mask=tm.getAllowedNetworkTypesForReason(reasons[i]);b.append("0x").append(Long.toHexString(mask)).append(" | NR autorisé = ").append((mask&TelephonyManager.NETWORK_TYPE_BITMASK_NR)!=0).append("\n");}
                catch(SecurityException e){b.append("accès privilégié refusé\n");}
                catch(RuntimeException e){b.append("indisponible : ").append(e.getClass().getSimpleName()).append("\n");}
            }
        }
        b.append("\n=== ENREGISTREMENT RÉSEAU ===\n");
        try{
            ServiceState ss=tm.getServiceState();
            if(ss==null){b.append("ServiceState indisponible\n");}
            else{
                b.append("État service : ").append(ss.getState()).append("\n");
                int[] widths=ss.getCellBandwidths();
                b.append("Largeurs de bande rapportées (kHz, RAT non distinguée) : ").append(Arrays.toString(widths)).append("\n");
                boolean seen=false;
                for(NetworkRegistrationInfo n:ss.getNetworkRegistrationInfoList()){
                    if(n.getTransportType()!=AccessNetworkConstants.TRANSPORT_TYPE_WWAN)continue;
                    seen=true;
                    b.append("Domaine ").append(n.getDomain()==NetworkRegistrationInfo.DOMAIN_PS?"PS données":n.getDomain()==NetworkRegistrationInfo.DOMAIN_CS?"CS voix":String.valueOf(n.getDomain()));
                    b.append(" | RAT ").append(rat(n.getAccessNetworkTechnology())).append(" | enregistré ").append(Build.VERSION.SDK_INT>=34?n.isNetworkRegistered():n.isRegistered()).append("\n");
                    if(Build.VERSION.SDK_INT>=35){
                        try{Object cause=NetworkRegistrationInfo.class.getMethod("getRejectCause").invoke(n);b.append("  Cause de rejet : ").append(cause).append(" (0 = non rapportée)\n");}
                        catch(Exception e){b.append("  Cause de rejet non exposée\n");}
                    }else b.append("  Cause de rejet : API 35 nécessaire\n");
                }
                if(!seen)b.append("Aucun enregistrement cellulaire exposé\n");
            }
        }catch(RuntimeException e){b.append("ServiceState non accessible : ").append(e.getClass().getSimpleName()).append("\n");}
        b.append("\n=== PORTEUSES PHYSIQUES ===\n").append(physicalReport).append("\n");
        b.append("Configuration Samsung CSC/OMC et combinaisons modem : non exposées par les API publiques.\n");
    }
    private void refresh(){
        if(tm==null)return;
        StringBuilder b=new StringBuilder("Modèle : "+Build.MODEL+"\nAndroid API : "+Build.VERSION.SDK_INT+"\nFirmware : "+Build.DISPLAY+"\n");
        try{
            b.append("Opérateur SIM : ").append(tm.getSimOperator()).append("\nRéseau enregistré : ").append(tm.getNetworkOperator()).append("\n");
            int type=tm.getDataNetworkType();
            b.append("Type de données : ").append(rat(type)).append("\n");
            if(display!=null){
                int override=display.getOverrideNetworkType();
                b.append("Type affichage Android : ").append(override).append("\n");
                if(type==TelephonyManager.NETWORK_TYPE_NR)b.append("SA probable : données NR (à confirmer par ServiceMode)\n");
                else if(type==TelephonyManager.NETWORK_TYPE_LTE&&(override==3||override==4||override==5))b.append("LTE + indicateur 5G : NSA probable ou disponible; pas preuve de NR actif\n");
                else b.append("SA non observée\n");
            }else b.append("Indicateur d’affichage : indisponible\n");
        }catch(RuntimeException e){b.append("État radio indisponible : ").append(e.getClass().getSimpleName()).append("\n");}
        try{
            CarrierConfigManager cc=getSystemService(CarrierConfigManager.class);
            PersistableBundle config=Build.VERSION.SDK_INT>=34?cc.getConfigForSubId(sub,KEYS):cc.getConfigForSubId(sub);
            if(config==null||config.isEmpty()){b.append("\nCarrierConfig inaccessible\n");}
            else{
                b.append("\nCarrierConfig identifié : ").append(CarrierConfigManager.isConfigForIdentifiedCarrier(config)).append("\n");
                int[] nr=config.getIntArray(KEYS[0]);
                b.append("Disponibilités NR : ").append(nr==null?"non exposées":Arrays.toString(nr)).append("\n");
                if(nr!=null){boolean sa=false,nsa=false;for(int n:nr){sa|=n==CarrierConfigManager.CARRIER_NR_AVAILABILITY_SA;nsa|=n==CarrierConfigManager.CARRIER_NR_AVAILABILITY_NSA;}b.append("SA configurée : ").append(sa).append("\nNSA configurée : ").append(nsa).append("\n");}
                b.append("Version CarrierConfig : ").append(config.getString(KEYS[2],"inconnue")).append("\n");
            }
        }catch(RuntimeException e){b.append("\nCarrierConfig indisponible : ").append(e.getClass().getSimpleName()).append("\n");}
        b.append("\nBandes NR (cache Android, facultatif) :\n");
        if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED)b.append("Permission précise non accordée.\n");
        else try{
            java.util.List<CellInfo> cells=tm.getAllCellInfo();int count=0;
            if(cells!=null)for(CellInfo c:cells)if(c instanceof CellInfoNr&&(c.isRegistered()||c.getCellConnectionStatus()==CellInfo.CONNECTION_SECONDARY_SERVING)){
                CellIdentityNr id=(CellIdentityNr)((CellInfoNr)c).getCellIdentity();
                b.append("NR bande(s) ").append(Arrays.toString(id.getBands())).append(" | état ").append(c.getCellConnectionStatus()).append("\n");count++;
            }
            if(count==0)b.append("Aucune cellule NR servante exposée.\n");
        }catch(RuntimeException e){b.append("Bandes indisponibles.\n");}
        appendNetworkDetails(b);
        b.append("\n=== KERNELSU : CACHE RADIO ===\n").append(rootReport).append("\n");
        b.append("\nLes données du modem sont des instantanés ; aucune absence de donnée ne prouve une incompatibilité.\n");
        report.setText(b.toString());
    }
}
