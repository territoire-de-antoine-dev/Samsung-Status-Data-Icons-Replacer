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
    private TelephonyManager tm;
    private DisplayListener listener;
    private TelephonyDisplayInfo display;
    private boolean running;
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
        TextView title=new TextView(this);title.setText("Free Mobile — Radio Audit");title.setTextSize(25);layout.addView(title);
        TextView note=new TextView(this);note.setText("Lecture seule. Aucun root, aucun changement de réseau. Le rapport ne contient ni IMEI, ni IMSI, ni numéro de téléphone, ni identifiant de cellule.");layout.addView(note);
        Button run=new Button(this);run.setText("Diagnostiquer");layout.addView(run);
        Button bands=new Button(this);bands.setText("Autoriser les bandes (facultatif)");layout.addView(bands);
        Button copy=new Button(this);copy.setText("Copier le rapport");layout.addView(copy);
        report=new TextView(this);report.setTextIsSelectable(true);report.setText("Appuyez sur Diagnostiquer.");layout.addView(report);
        ScrollView scroll=new ScrollView(this);scroll.addView(layout);setContentView(scroll);
        run.setOnClickListener(v->startAudit());
        bands.setOnClickListener(v->requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},2));
        copy.setOnClickListener(v->{ClipboardManager cb=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);cb.setPrimaryClip(ClipData.newPlainText("Radio audit",report.getText()));Toast.makeText(this,"Rapport copié",Toast.LENGTH_SHORT).show();});
    }
    private void startAudit(){
        if(checkSelfPermission(Manifest.permission.READ_PHONE_STATE)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.READ_PHONE_STATE},1);return;
        }
        stopListener();display=null;
        sub=SubscriptionManager.getActiveDataSubscriptionId();
        if(!SubscriptionManager.isValidSubscriptionId(sub)){report.setText("Aucune SIM de données active.");return;}
        tm=getSystemService(TelephonyManager.class).createForSubscriptionId(sub);
        listener=new DisplayListener();
        try{tm.registerTelephonyCallback(getMainExecutor(),listener);running=true;}catch(RuntimeException ignored){}
        refresh();
    }
    private final class DisplayListener extends TelephonyCallback implements TelephonyCallback.DisplayInfoListener{
        @Override public void onDisplayInfoChanged(TelephonyDisplayInfo info){display=info;refresh();}
    }
    private void stopListener(){if(running&&tm!=null&&listener!=null){try{tm.unregisterTelephonyCallback(listener);}catch(RuntimeException ignored){}}running=false;}
    @Override public void onStop(){stopListener();super.onStop();}
    @Override public void onRequestPermissionsResult(int code,String[] p,int[] grants){super.onRequestPermissionsResult(code,p,grants);startAudit();}
    private static String rat(int n){return n==TelephonyManager.NETWORK_TYPE_NR?"NR (5G)":n==TelephonyManager.NETWORK_TYPE_LTE?"LTE (4G)":"Type Android "+n;}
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
        b.append("\nNR-CA : non confirmable par cette API seule. Plusieurs bandes visibles ne prouvent pas une agrégation active.\n");
        report.setText(b.toString());
    }
}
