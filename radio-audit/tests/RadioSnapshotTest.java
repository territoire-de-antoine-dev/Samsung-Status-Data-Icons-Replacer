package fr.radioaudit;
public final class RadioSnapshotTest {
    public static void main(String[] args){
        String raw="Phone Id=0\nmCallIncomingNumber=0612345678\nmAllowedNetworkTypeReason=2\nmAllowedNetworkTypeValue=524288\n"+
          "mPhysicalChannelConfigs=[{mConnectionStatus=PrimaryServing,mCellBandwidthDownlinkKhz=90000,mNetworkType=NR,mPhysicalCellId=222222,mBand=78},{mConnectionStatus=SecondaryServing,mCellBandwidthDownlinkKhz=10000,mNetworkType=NR,mContextIds=[12345,67890],mBand=28}]\n"+
          "Phone Id=1\nmPhysicalChannelConfigs=[]\nCSC ro.csc.sales_code=XAA\n";
        String out=RadioSnapshot.parse(raw);
        if(!out.contains("NR servantes identifiées : 2")||!out.contains("bande=78")||!out.contains("bande=28")||!out.contains("XAA")||!out.contains("Aucune porteuse décodable"))throw new AssertionError(out);
        for(String secret:new String[]{"0612345678","222222","12345","67890"})if(out.contains(secret))throw new AssertionError("Privacy leak");
        if(RadioSnapshot.parse("private=12345678").contains("12345678"))throw new AssertionError("Unexpected output");
        System.out.println("Radio snapshot whitelist tests passed");
    }
}
