package meow.ancient.client.navigation;

import org.junit.Test;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import meow.ancient.client.navigation.baritone.api.IBaritone;
import meow.ancient.client.navigation.baritone.api.Settings;
import meow.ancient.client.navigation.baritone.api.pathing.calc.IPath;
import meow.ancient.client.navigation.baritone.api.pathing.goals.Goal;
import net.minecraft.client.player.LocalPlayer;
import static org.junit.Assert.assertTrue;

public class BaritoneJvmApiTest {
    private static String type(Class<?> type) {
        return type.getName().replace("meow.ancient.client.navigation.baritone", "baritone");
    }

    private static String parameters(Class<?>[] types) {
        return Arrays.stream(types).map(BaritoneJvmApiTest::type).collect(Collectors.joining(","));
    }

    private static boolean visible(int modifiers) {
        return Modifier.isPublic(modifiers) || Modifier.isProtected(modifiers);
    }

    private static Set<String> members(Class<?> clazz) {
        Set<String> members = new HashSet<>();
        for (Method method : clazz.getDeclaredMethods()) {
            if (visible(method.getModifiers()) && !method.isSynthetic()) {
                members.add("method " + method.getName() + "(" + parameters(method.getParameterTypes()) + "):"
                    + type(method.getReturnType()) + ":static=" + Modifier.isStatic(method.getModifiers()));
            }
        }
        for (Field field : clazz.getDeclaredFields()) {
            if (visible(field.getModifiers()) && !field.isSynthetic()) {
                members.add("field " + field.getName() + ":" + type(field.getType())
                    + ":static=" + Modifier.isStatic(field.getModifiers()));
            }
        }
        for (Constructor<?> constructor : clazz.getDeclaredConstructors()) {
            if (visible(constructor.getModifiers()) && !constructor.isSynthetic()) {
                members.add("constructor (" + parameters(constructor.getParameterTypes()) + ")");
            }
        }
        return members;
    }

    @Test
    public void everyPublishedApiMemberRetainsItsJvmDescriptor() throws Exception {
        ClassLoader loader = getClass().getClassLoader();
        var source = loader.getResourceAsStream("baritone-api-classes.txt");
        if (source == null) throw new IllegalStateException("Missing upstream API class index");
        List<String> missing = new ArrayList<>();
        try (var reader = new BufferedReader(new InputStreamReader(source, StandardCharsets.UTF_8))) {
            for (String name : reader.lines().toList()) {
                Class<?> original = Class.forName(name, false, loader);
                if (!visible(original.getModifiers()) || original.isAnonymousClass() || original.isSynthetic()) continue;
                Class<?> port = Class.forName(name.replaceFirst("^baritone", "meow.ancient.client.navigation.baritone"), false, loader);
                Set<String> expected = members(original);
                expected.removeAll(members(port));
                for (String member : expected) missing.add(name + " " + member);
            }
        }
        assertTrue(String.join("\n", missing), missing.isEmpty());
    }

    @Test
    public void ancientBaritoneExposesStaticJvmEntrypoints() throws Exception {
        Class<?> facade = AncientBaritone.class;
        assertStaticMethod(facade, "getApi", IBaritone.class);
        assertStaticMethod(facade, "getSettings", Settings.class);
        assertStaticMethod(facade, "getStatus", AncientBaritone.Status.class);
        assertStaticMethod(facade, "getPath", IPath.class);
        assertStaticMethod(facade, "forPlayer", IBaritone.class, LocalPlayer.class);
        assertStaticMethod(facade, "command", boolean.class, String.class);
        assertStaticMethod(facade, "goto", boolean.class, Goal.class);
        assertStaticMethod(facade, "fly", boolean.class, Goal.class);
        assertStaticMethod(facade, "fly", boolean.class, Goal.class, double.class);
        assertStaticMethod(facade, "elytra", boolean.class, Goal.class);
        assertStaticMethod(facade, "pause", boolean.class);
        assertStaticMethod(facade, "resume", boolean.class);
        assertStaticMethod(facade, "stop", boolean.class);
    }

    private static void assertStaticMethod(Class<?> owner, String name, Class<?> returnType, Class<?>... params) throws Exception {
        Method method = owner.getMethod(name, params);
        assertTrue(owner.getName() + "." + name + " must be static", Modifier.isStatic(method.getModifiers()));
        assertTrue(owner.getName() + "." + name + " return type mismatch", returnType.equals(method.getReturnType()));
    }
}
