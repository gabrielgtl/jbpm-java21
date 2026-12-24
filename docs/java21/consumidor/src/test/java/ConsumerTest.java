import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.Properties;
import java.util.TimeZone;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.script.ScriptEngineManager;
import com.thoughtworks.xstream.XStream;
import org.junit.Test;
import org.kie.api.io.ResourceType;
import org.kie.api.runtime.KieSession;
import org.kie.api.runtime.process.ProcessInstance;
import org.kie.internal.runtime.conf.DeploymentDescriptor;
import org.kie.internal.runtime.conf.RuntimeStrategy;
import org.kie.internal.runtime.manager.deploy.DeploymentDescriptorIO;
import org.kie.internal.utils.KieHelper;
import org.kie.soup.xstream.XStreamUtils;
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

    @Test
    public void readsKjarDeploymentDescriptor() {
        // JAXB left the JDK in Java 11. Without jaxb-runtime this fails here with NoClassDefFoundError
        // (javax/xml/bind/JAXBContext), or with "Implementation of JAXB-API has not been found" in modules
        // that bring only the API, such as jbpm-runtime-manager
        String xml = "<deployment-descriptor xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\">"
                + "<runtime-strategy>PER_PROCESS_INSTANCE</runtime-strategy></deployment-descriptor>";
        DeploymentDescriptor descriptor =
                DeploymentDescriptorIO.fromXml(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        assertEquals(RuntimeStrategy.PER_PROCESS_INSTANCE, descriptor.getRuntimeStrategy());
    }

    @Test
    public void xstreamKeepsJdkTypes() {
        // jBPM serializes with this XStream. On Java 17+ these JDK types need the --add-opens of the surefire argLine
        XStream xstream = XStreamUtils.createTrustingXStream();
        Map<String, Object> value = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        value.put("list", Collections.unmodifiableList(Arrays.asList("a", "b")));
        value.put("props", new Properties());
        value.put("zone", TimeZone.getTimeZone("America/Argentina/Buenos_Aires"));
        value.put("cow", new CopyOnWriteArrayList<>(Arrays.asList("c")));
        Object back = xstream.fromXML(xstream.toXML(value));
        assertEquals(value, back);
        assertSame(String.CASE_INSENSITIVE_ORDER, ((TreeMap<?, ?>) back).comparator());
    }
}
