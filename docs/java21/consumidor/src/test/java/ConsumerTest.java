import javax.script.ScriptEngineManager;
import org.junit.Test;
import org.kie.api.io.ResourceType;
import org.kie.api.runtime.KieSession;
import org.kie.api.runtime.process.ProcessInstance;
import org.kie.internal.utils.KieHelper;
import static org.junit.Assert.*;

public class ConsumerTest {
    @Test
    public void runEmbeddedProcess() throws Exception {
        assertEquals(42, ((Number) new ScriptEngineManager().getEngineByName("JavaScript").eval("6*7")).intValue());
        assertEquals(42, org.mvel2.MVEL.eval("6*7"));
        KieSession session = new KieHelper()
                .addResource(org.kie.internal.io.ResourceFactory.newClassPathResource("demo.bpmn2"), ResourceType.BPMN2)
                .build().newKieSession();
        try {
            assertEquals(ProcessInstance.STATE_COMPLETED, session.startProcess("demo").getState());
        } finally {
            session.dispose();
        }
    }
}
