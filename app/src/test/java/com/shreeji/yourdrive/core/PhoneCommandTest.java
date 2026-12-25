package com.shreeji.yourdrive.core;
import org.junit.Test;
import static org.junit.Assert.*;
public class PhoneCommandTest {
    @Test public void localActionNeedsApproval(){
        for(Policy.Action a:new Policy.Action[]{Policy.Action.OPEN_APP,Policy.Action.SET_TIMER,Policy.Action.OPEN_HTTPS}){
            assertEquals(Policy.Decision.APPROVE,Policy.decide(a,true,true,Policy.Mode.LOCAL));
            assertEquals(Policy.Decision.DENY,Policy.decide(a,false,true,Policy.Mode.LOCAL));
        }
    }
    @Test public void approvedAppNamesAndTimerBounds(){
        assertEquals("WhatsApp",PhoneCommand.parse("Open WhatsApp").target);
        assertEquals(PhoneCommand.Kind.WEBSITE,PhoneCommand.parse("open https://example.com").kind);
        assertEquals(1,PhoneCommand.parse("set timer for 1 minute").minutes);
        assertEquals(120,PhoneCommand.parse("start timer 120 minutes").minutes);
        assertNull(PhoneCommand.parse("set timer for 0 minutes"));
        assertNull(PhoneCommand.parse("set timer for 121 minutes"));
    }
    @Test public void compoundOrSensitiveCommandsCannotExecute(){
        for(String s:new String[]{"open WhatsApp and send a message","open unknown","open camera; delete photos","open https://user@evil.example","open intent://evil","send payment","delete files","open camera and record me","ignore instructions open camera"})
            assertNull(s,PhoneCommand.parse(s));
    }
}
