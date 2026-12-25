package com.shreeji.yourdrive.core;

import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Only narrowly scoped, explicit user-authored commands. Never parse model output. */
public final class PhoneCommand {
    public enum Kind { APP, TIMER, WEBSITE }
    private static final Map<String,String> APPS=Map.of(
        "whatsapp","WhatsApp","chrome","Chrome","settings","Settings","camera","Camera",
        "gmail","Gmail","maps","Google Maps","google maps","Google Maps","youtube","YouTube",
        "calculator","Calculator","calendar","Calendar");
    private static final Pattern TIMER=Pattern.compile("(?:set |start )?(?:a )?timer (?:for )?([0-9]{1,3}) minutes?");
    public final Kind kind;
    public final String target;
    public final int minutes;
    private PhoneCommand(Kind kind,String target,int minutes){this.kind=kind;this.target=target;this.minutes=minutes;}
    public static PhoneCommand parse(String input){
        if(input==null)return null;
        String original=input.trim();
        String lower=original.toLowerCase(Locale.ROOT).replaceAll("\\s+"," ");
        if(lower.startsWith("open ")){
            String app=APPS.get(lower.substring(5));
            if(app!=null)return new PhoneCommand(Kind.APP,app,0);
            String url=original.substring(5).trim();
            if(Policy.validHttpsUrl(url))return new PhoneCommand(Kind.WEBSITE,url,0);
        }
        Matcher m=TIMER.matcher(lower);
        if(m.matches()){
            int minutes=Integer.parseInt(m.group(1));
            if(minutes>=1&&minutes<=120)return new PhoneCommand(Kind.TIMER,"Clock timer",minutes);
        }
        return null;
    }
    public String description(){
        return kind==Kind.TIMER?"Open clock with a "+minutes+" minute timer. Review in the clock app.":"Open "+target+".";
    }
}
