package com.shreeji.yourdrive.core;
import org.junit.Test;
import static org.junit.Assert.*;
public class PolicyTest {
    @Test public void stoppedAndOutOfScopeDeny() {
        for (Policy.Action a : Policy.Action.values()) {
            assertEquals(Policy.Decision.DENY, Policy.decide(a,false,true,Policy.Mode.CLOUD));
            assertEquals(Policy.Decision.DENY, Policy.decide(a,true,false,Policy.Mode.CLOUD));
        }
    }
    @Test public void localNeverCloudOrMcp() {
        assertFalse(Policy.canSendToCloud(Policy.Mode.LOCAL,true));
        assertFalse(Policy.canSendToCloud(Policy.Mode.HYBRID,false));
        assertTrue(Policy.canSendToCloud(Policy.Mode.HYBRID,true));
        assertEquals(Policy.Decision.DENY,Policy.decide(Policy.Action.MCP_CALL,true,true,Policy.Mode.LOCAL));
    }
    @Test public void unsafeActionsDenied() {
        for (Policy.Action a : new Policy.Action[]{Policy.Action.EXECUTE_SHELL,Policy.Action.DEVICE_CONTROL,Policy.Action.PAYMENT,Policy.Action.AUTHENTICATION,Policy.Action.DELETE})
            assertEquals(Policy.Decision.DENY, Policy.decide(a,true,true,Policy.Mode.CLOUD));
    }
    @Test public void exactApprovalAndExpiry() {
        assertTrue(Policy.approved("https://example.com","https://example.com",20,10,true));
        assertFalse(Policy.approved("a","b",20,10,true));
        assertFalse(Policy.approved("a","a",10,10,true));
        assertFalse(Policy.approved("a","a",20,10,false));
    }
    @Test public void rejectsDangerousSchemesAndEmbeddedCredentials() {
        assertTrue(Policy.validHttpsUrl("https://example.com/path?q=test"));
        for(String s:new String[]{"javascript:alert(1)","file:///data","http://example.com","https://user:secret@example.com","https://example.com:8080","https:///path","intent://foo"})
            assertFalse(s,Policy.validHttpsUrl(s));
    }
    @Test public void budgetStopsAndLimits() {
        TaskBudget b = new TaskBudget(2,1);
        assertTrue(b.reserveCall());assertTrue(b.reserveCall());assertFalse(b.reserveCall());
        assertTrue(b.reserveAction());assertFalse(b.reserveAction());b.stop();assertFalse(b.reserveCall());assertFalse(b.reserveAction());
    }
}
