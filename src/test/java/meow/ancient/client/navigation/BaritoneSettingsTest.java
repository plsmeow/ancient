package meow.ancient.client.navigation;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.BeforeClass;
import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import static org.junit.Assert.*;

public class BaritoneSettingsTest {
    @BeforeClass
    public static void initializeRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static Object freshSettings(Class<?> type) throws Exception {
        var constructor = type.getDeclaredConstructor();
        constructor.setAccessible(true);
        return constructor.newInstance();
    }

    private static String normalized(Type type) {
        return type.getTypeName().replace("meow.ancient.client.navigation.baritone", "baritone")
            .replace("? extends ", "");
    }

    @Test
    public void settingFieldsPreserveGenericTypesDefaultsAndDiscovery() throws Exception {
        Class<?> javaClass = baritone.api.Settings.class;
        Class<?> kotlinClass = meow.ancient.client.navigation.baritone.api.Settings.class;
        Object javaSettings = freshSettings(javaClass);
        Object kotlinSettings = freshSettings(kotlinClass);
        Map<?, ?> discovered = (Map<?, ?>) kotlinClass.getField("byLowerName").get(kotlinSettings);
        for (Field original : javaClass.getFields()) {
            if (!original.getType().getName().equals("baritone.api.Settings$Setting")) continue;
            Field port = kotlinClass.getField(original.getName());
            assertTrue(port.getGenericType() instanceof ParameterizedType);
            assertEquals(original.getName(), normalized(original.getGenericType()), normalized(port.getGenericType()));
            Object a = original.get(javaSettings);
            Object b = port.get(kotlinSettings);
            assertSame(b, discovered.get(original.getName().toLowerCase(java.util.Locale.ROOT)));
            Object value = a.getClass().getField("defaultValue").get(a);
            Object translated = b.getClass().getField("defaultValue").get(b);
            assertSame(translated, b.getClass().getField("value").get(b));
            assertEquals(original.getName(), a.getClass().getMethod("isJavaOnly").invoke(a),
                b.getClass().getMethod("isJavaOnly").invoke(b));
            if (original.getName().equals("prefix")) {
                assertEquals(",", translated);
            } else if (original.getName().equals("renderPathAsLine")) {
                assertEquals(true, translated);
            } else if (original.getName().equals("pathRenderLineWidthPixels")) {
                assertEquals(2.5f, ((Number) translated).floatValue(), 0.0f);
            } else if (original.getName().equals("goalRenderLineWidthPixels")) {
                assertEquals(2.0f, ((Number) translated).floatValue(), 0.0f);
            } else if (!(value instanceof Consumer<?>) && !(value instanceof BiConsumer<?, ?>)) {
                assertEquals(original.getName(), value, translated);
            }
        }
        Object speed = discovered.get("flyspeed");
        assertNotNull(speed);
        assertEquals(2.0, ((Number) speed.getClass().getField("value").get(speed)).doubleValue(), 0.0);
        assertEquals(Double.class, speed.getClass().getMethod("getValueClass").invoke(speed));
    }
}
