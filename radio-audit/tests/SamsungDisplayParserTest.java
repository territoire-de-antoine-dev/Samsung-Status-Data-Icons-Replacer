package fr.radioaudit;
public final class SamsungDisplayParserTest {
    public static void main(String[] args){
        String raw="GUTI:secret-123456789\nLTE RRC:CONN BAND:3 BW:15\nNR_BAND: n78\nNR_ARFCN: 643392\nNR_BW: 70\nNR_SB Status: LTE+NR\nNR_PCI: 553\nDCNR_RESTRICTION: FALSE\n";
        String out=SamsungDisplayParser.parse(raw);
        for(String expected:new String[]{"Bande(s) NR : n78","NR-ARFCN : 643392","NR BW (MHz affichés) : 70","Bande LTE : 3","NR SB Status : LTE+NR","aucun indicateur explicite"})
            if(!out.contains(expected))throw new AssertionError(out);
        for(String forbidden:new String[]{"GUTI","secret","123456789","PCI","553","DCNR_RESTRICTION"})
            if(out.contains(forbidden))throw new AssertionError("Unexpected data: "+forbidden);
        if(!SamsungDisplayParser.parse("NR_BAND: n28").contains("Bande affichée : n28"))throw new AssertionError("n28");
        if(!SamsungDisplayParser.parse("NR_ARFCN: 643392").contains("n78/n77"))throw new AssertionError("Ambiguity lost");
        if(!SamsungDisplayParser.parse("DC-HSDPA: ACTIVE").contains("DC-HSPA (libellé affiché) : ACTIVE"))throw new AssertionError("DC");
        if(!SamsungDisplayParser.parse("NR_BAND: n78\nNR_BAND: n28").contains("AMBIGU"))throw new AssertionError("conflict");
        if(!SamsungDisplayParser.parse("NR_ARFCN: 0\nNR_BW: 0\nIMEI: 123456789012345").isEmpty())throw new AssertionError("invalid input");
        System.out.println("Samsung display parser: whitelist and ambiguity tests passed");
    }
}
