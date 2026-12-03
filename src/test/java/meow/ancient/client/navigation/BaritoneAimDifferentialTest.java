package meow.ancient.client.navigation;

import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.server.Bootstrap;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import sun.misc.Unsafe;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;

public class BaritoneAimDifferentialTest {
    private static final String ORIGINAL = "baritone";
    private static final String PORT = "meow.ancient.client.navigation.baritone";
    private final List<SettingValue> savedSettings = new ArrayList<>();
    private Minecraft minecraft;
    private Options options;

    @BeforeClass
    public static void initializeRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Before
    public void createHeadlessFixture() throws Exception {
        Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        Unsafe unsafe = (Unsafe) unsafeField.get(null);
        minecraft = (Minecraft) unsafe.allocateInstance(Minecraft.class);
        options = (Options) unsafe.allocateInstance(Options.class);
        Field optionsField = Minecraft.class.getDeclaredField("options");
        optionsField.setAccessible(true);
        optionsField.set(minecraft, options);
        sensitivity(0.5);
        for (String prefix : new String[]{ORIGINAL, PORT}) {
            Object settings = Class.forName(prefix + ".api.BaritoneAPI").getMethod("getSettings").invoke(null);
            for (String name : new String[]{"randomLooking", "randomLooking113"}) {
                Object setting = settings.getClass().getField(name).get(settings);
                Field value = setting.getClass().getField("value");
                savedSettings.add(new SettingValue(setting, value, value.get(setting)));
                value.set(setting, name.equals("randomLooking") ? 0.37 : 0.83);
            }
        }
    }

    @After
    public void restoreSettings() throws Exception {
        for (SettingValue saved : savedSettings) {
            saved.field.set(saved.setting, saved.value);
        }
    }

    @Test
    public void peekPreservesFloatBitsAtPitchAndMouseThresholds() throws Exception {
        float[] pitches = {-90f, Math.nextDown(-20f), -20f, Math.nextUp(-20f), -0.0f, 0.0f,
            Math.nextDown(10f), 10f, Math.nextUp(10f), 90f};
        for (double sensitivity : new double[]{0.0, 0.123456789, 0.5, 1.0}) {
            sensitivity(sensitivity);
            Pair pair = pair(0x4D595DF4D0F33173L);
            for (float pitch : pitches) {
                pair.previous(-179.875f, pitch);
                pair.peek(-180.125f, pitch);
                pair.peek(-180.125f, Math.nextUp(pitch));
                pair.peek(720.0625f, Math.nextDown(pitch));
                pair.peek(0f, -120f);
                pair.peek(-0.0f, 120f);
            }
            for (int i = 0; i < 12; i++) {
                pair.advance(1);
                pair.previous(i * 13.125f - 90f, pitches[i % pitches.length]);
                pair.peek(179.9375f - i, pitches[i % pitches.length]);
            }
        }
    }

    @Test
    public void nextRotationAndForksKeepIndependentDeterministicHistories() throws Exception {
        for (double sensitivity : new double[]{0.05, 0.5, 0.95}) {
            sensitivity(sensitivity);
            Pair root = pair(0x0123456789ABCDEFL);
            root.previous(123.25f, -27.5f);
            root.advance(7);
            Pair branch = root.fork();
            Pair control = root.fork();
            Pair sibling = root.fork();
            Pair siblingControl = root.fork();
            for (int i = 0; i < 24; i++) {
                root.previous(-160f + i * 9.25f, -35f + i);
                root.next(280f - i * 7.75f, 30f - i * 1.375f);
                root.advance(i % 3);
                branch.peek(45.0625f + i, -22.5f);
                Bits actual = branch.next(45.0625f + i, -22.5f);
                Bits expected = control.next(45.0625f + i, -22.5f);
                assertEquals("source activity or peek changed fork at " + i, expected, actual);
                branch.advance(i % 2);
                control.advance(i % 2);
                assertEquals("sibling shared another fork's state at " + i,
                    siblingControl.next(-90f + i, 11.25f), sibling.next(-90f + i, 11.25f));
            }
            Pair nested = branch.fork();
            Pair nestedControl = branch.fork();
            branch.advance(11);
            for (int i = 0; i < 8; i++) {
                assertEquals("nested fork changed when its parent advanced",
                    nestedControl.next(12.5f * i, -40f + i), nested.next(12.5f * i, -40f + i));
            }
        }
    }

    @Test
    public void advanceMatchesRepeatedTicksAndNonpositiveAdvanceDoesNothing() throws Exception {
        Pair root = pair(-700000000000000001L);
        root.previous(-0.0f, 10f);
        root.advance(3);
        Pair advanced = root.fork();
        Pair ticked = root.fork();
        Pair untouched = root.fork();
        Pair negative = root.fork();
        Pair zero = root.fork();
        negative.advance(-19);
        negative.advance(Integer.MIN_VALUE);
        zero.advance(0);
        for (int i = 0; i < 16; i++) {
            float yaw = 185.125f - i * 11.5f;
            float pitch = -25.75f + i * 2.25f;
            Bits expected = untouched.next(yaw, pitch);
            assertEquals("negative advance changed next rotation", expected, negative.next(yaw, pitch));
            assertEquals("zero advance changed next rotation", expected, zero.next(yaw, pitch));
            int count = i % 5;
            advanced.advance(count);
            for (int tick = 0; tick < count; tick++) {
                ticked.tick();
            }
            assertEquals("advance differs from repeated ticks", ticked.next(yaw, pitch), advanced.next(yaw, pitch));
        }
    }

    private void sensitivity(double value) throws Exception {
        OptionInstance<Double> sensitivity = new OptionInstance<>(
            "options.sensitivity", OptionInstance.noTooltip(),
            (caption, current) -> caption, OptionInstance.UnitDouble.INSTANCE, value, OptionInstance.NO_ACTION);
        Field field = Options.class.getDeclaredField("sensitivity");
        field.setAccessible(true);
        field.set(options, sensitivity);
    }

    private Pair pair(long seed) throws Exception {
        return new Pair(new Processor(ORIGINAL, minecraft, seed), new Processor(PORT, minecraft, seed));
    }

    private record SettingValue(Object setting, Field field, Object value) {
    }

    private record Bits(int yaw, int pitch) {
        static Bits from(Object rotation) throws Exception {
            float yaw = (Float) rotation.getClass().getMethod("getYaw").invoke(rotation);
            float pitch = (Float) rotation.getClass().getMethod("getPitch").invoke(rotation);
            return new Bits(Float.floatToRawIntBits(yaw), Float.floatToRawIntBits(pitch));
        }
    }

    private static final class Pair {
        private final Processor original;
        private final Processor port;

        private Pair(Processor original, Processor port) {
            this.original = original;
            this.port = port;
        }

        void previous(float yaw, float pitch) {
            original.previous[0] = port.previous[0] = yaw;
            original.previous[1] = port.previous[1] = pitch;
        }

        Bits peek(float yaw, float pitch) throws Exception {
            Bits expected = original.rotation("peekRotation", yaw, pitch);
            Bits actual = port.rotation("peekRotation", yaw, pitch);
            assertEquals("peekRotation(" + yaw + ", " + pitch + ")", expected, actual);
            return actual;
        }

        Bits next(float yaw, float pitch) throws Exception {
            Bits expected = original.rotation("nextRotation", yaw, pitch);
            Bits actual = port.rotation("nextRotation", yaw, pitch);
            assertEquals("nextRotation(" + yaw + ", " + pitch + ")", expected, actual);
            return actual;
        }

        void advance(int count) throws Exception {
            original.call("advance", new Class<?>[]{int.class}, count);
            port.call("advance", new Class<?>[]{int.class}, count);
        }

        void tick() throws Exception {
            original.call("tick", new Class<?>[0]);
            port.call("tick", new Class<?>[0]);
        }

        Pair fork() throws Exception {
            return new Pair(original.fork(), port.fork());
        }
    }

    private static final class Processor {
        private final Class<?> abstractType;
        private final Constructor<?> rotationConstructor;
        private final Object processor;
        private final float[] previous;

        Processor(String prefix, Minecraft minecraft, long seed) throws Exception {
            abstractType = Class.forName(prefix + ".behavior.LookBehavior$AbstractAimProcessor");
            Class<?> rotationType = Class.forName(prefix + ".api.utils.Rotation");
            rotationConstructor = rotationType.getConstructor(float.class, float.class);
            previous = new float[]{0f, 0f};
            Class<?> contextType = Class.forName(prefix + ".api.utils.IPlayerContext");
            Object context = Proxy.newProxyInstance(contextType.getClassLoader(), new Class<?>[]{contextType},
                (proxy, method, args) -> switch (method.getName()) {
                    case "minecraft" -> minecraft;
                    case "playerRotations" -> rotationConstructor.newInstance(previous[0], previous[1]);
                    default -> throw new AssertionError("Unexpected player context access: " + method);
                });
            Class<?> aimType = Class.forName(prefix + ".behavior.LookBehavior$AimProcessor");
            Constructor<?> constructor = aimType.getDeclaredConstructor(contextType);
            constructor.setAccessible(true);
            processor = constructor.newInstance(context);
            Field randomField = abstractType.getDeclaredField("rand");
            randomField.setAccessible(true);
            Object random = randomField.get(processor);
            Object seeded = random.getClass().getConstructor(long.class).newInstance(seed);
            Field state = random.getClass().getDeclaredField("s");
            state.setAccessible(true);
            long[] source = (long[]) state.get(seeded);
            long[] target = (long[]) state.get(random);
            System.arraycopy(source, 0, target, 0, source.length);
        }

        private Processor(Processor source, Object processor) {
            abstractType = source.abstractType;
            rotationConstructor = source.rotationConstructor;
            previous = source.previous;
            this.processor = processor;
        }

        Object call(String name, Class<?>[] types, Object... args) throws Exception {
            Method method = abstractType.getDeclaredMethod(name, types);
            method.setAccessible(true);
            return method.invoke(processor, args);
        }

        Bits rotation(String method, float yaw, float pitch) throws Exception {
            Object target = rotationConstructor.newInstance(yaw, pitch);
            return Bits.from(call(method, new Class<?>[]{rotationConstructor.getDeclaringClass()}, target));
        }

        Processor fork() throws Exception {
            return new Processor(this, call("fork", new Class<?>[0]));
        }
    }
}
