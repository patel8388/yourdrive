package inc.`fun`.joyride

import android.app.Application
import androidx.test.platform.app.InstrumentationRegistry
import com.shreeji.yourdrive.ai.*
import com.shreeji.yourdrive.ui.DriveViewModel
import org.junit.Assert.*
import org.junit.Test

// Only staged for disposable emulator builds. No real credentials or network.
class KeyStorageTest {
    @Test fun geminiSurvivesReopen(){
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
        val name = CloudSettings(Provider.GEMINI,"auto","",3).credentialName()
        val vault = Vault(app)
        check(!vault.present(name))
        val fixture="offline-test-"+java.util.UUID.randomUUID()
        val settings=app.getSharedPreferences("settings",0)
        val previous=settings.getInt("slot:GEMINI",1)
        try {
            val vm=DriveViewModel(app)
            vm.selectProvider(Provider.GEMINI)
            vm.selectSlot(3)
            assertTrue(vm.saveCloud(" $fixture "))
            val reopened=DriveViewModel(app)
            assertEquals(Provider.GEMINI,reopened.provider)
            assertEquals(3,reopened.keySlot)
            assertTrue(reopened.hasKey())
            assertEquals(fixture,Vault(app).get(name))
            val stored=app.getSharedPreferences("encrypted_credentials",0).getString(name,null)
            assertTrue(stored!=null && !stored.contains(fixture))
            reopened.removeKey()
            assertFalse(Vault(app).present(name))
        } finally {
            vault.put(name,"")
            settings.edit().putInt("slot:GEMINI",previous).commit()
        }
    }
}
