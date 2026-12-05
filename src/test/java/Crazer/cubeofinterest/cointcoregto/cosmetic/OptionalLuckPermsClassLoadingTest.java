package Crazer.cubeofinterest.cointcoregto.cosmetic;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class OptionalLuckPermsClassLoadingTest {
    private static final String SUBSCRIBER = "Crazer.cubeofinterest.cointcoregto.cosmetic.Cosmetics";
    private static final String CORE = "Crazer.cubeofinterest.cointcoregto.";

    @Test
    void forgeCanLoadAndInspectTheSubscriberWithoutTheServerPermissionMod() throws Exception {
        // Mirrors AutomaticEventSubscriber's class loading and event-bus method inspection.
        Class<?> subscriber = Class.forName(SUBSCRIBER, true, new WithoutLuckPerms());
        assertTrue(subscriber.getDeclaredMethods().length > 0);
        assertNotNull(subscriber.getDeclaredFields());
    }

    @Test
    void absentPermissionApiReturnsNoCosmeticEntitlement() throws Exception {
        Class<?> subscriber = Class.forName(SUBSCRIBER, true, new WithoutLuckPerms());
        Method allowed = Arrays.stream(subscriber.getDeclaredMethods())
                .filter(method -> method.getName().equals("allowed")).findFirst().orElseThrow();
        for (String field : new String[]{"prefix", "prefix_color", "name_color", "chat_color"})
            assertEquals(false, allowed.invoke(null, new Object[]{null, field}));
    }

    @Test
    void otherNewCommonSubscribersAlsoLoadWithoutLuckPerms() throws Exception {
        WithoutLuckPerms loader = new WithoutLuckPerms();
        for (String name : new String[]{CORE + "cosmetic.CosmeticCommands", CORE + "privilege.DonorPrivileges"}) {
            Class<?> subscriber = Class.forName(name, true, loader);
            assertTrue(subscriber.getDeclaredMethods().length > 0);
            assertNotNull(subscriber.getDeclaredFields());
        }
    }

    private static final class WithoutLuckPerms extends ClassLoader {
        WithoutLuckPerms() { super(OptionalLuckPermsClassLoadingTest.class.getClassLoader()); }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (name.startsWith("net.luckperms.")) throw new ClassNotFoundException("LuckPerms deliberately absent: " + name);
            if (!name.startsWith(CORE + "cosmetic.") && !name.startsWith(CORE + "privilege."))
                return super.loadClass(name, resolve);
            synchronized (getClassLoadingLock(name)) {
                Class<?> result = findLoadedClass(name);
                if (result == null) {
                    String resource = name.replace('.', '/') + ".class";
                    try (InputStream input = getParent().getResourceAsStream(resource)) {
                        if (input == null) throw new ClassNotFoundException(name);
                        byte[] bytes = input.readAllBytes();
                        result = defineClass(name, bytes, 0, bytes.length);
                    } catch (IOException error) {
                        throw new ClassNotFoundException(name, error);
                    }
                }
                if (resolve) resolveClass(result);
                return result;
            }
        }
    }
}
