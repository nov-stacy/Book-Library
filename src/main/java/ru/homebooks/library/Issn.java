package ru.homebooks.library;

import java.util.Locale;

/** ISSN identifies a continuing publication and may be shared by its issues. */
public final class Issn {
    private Issn() {}

    /** Decodes the ISSN carried by a checked 977-prefixed GTIN-13 barcode. */
    public static String fromEan13(String raw) {
        if(raw==null||!raw.matches("977[0-9]{10}"))return null;
        int eanSum=0;
        for(int i=0;i<13;i++)eanSum+=(raw.charAt(i)-'0')*(i%2==0?1:3);
        if(eanSum%10!=0)return null;
        String digits=raw.substring(3,10);
        int issnSum=0;
        for(int i=0;i<7;i++)issnSum+=(digits.charAt(i)-'0')*(8-i);
        int check=(11-issnSum%11)%11;
        return normalize(digits+(check==10?"X":Integer.toString(check)));
    }

    /** Returns the checked, canonical XXXX-XXXX value, or null for invalid input. */
    public static String normalize(String raw) {
        if(raw==null)return null;
        String value=raw.replaceAll("[\\s\\-–]", "").toUpperCase(Locale.ROOT);
        if(!value.matches("[0-9]{7}[0-9X]")||value.equals("00000000"))return null;
        int sum=0;
        for(int i=0;i<8;i++)sum+=(8-i)*(value.charAt(i)=='X'?10:value.charAt(i)-'0');
        return sum%11==0?value.substring(0,4)+"-"+value.substring(4):null;
    }
}
