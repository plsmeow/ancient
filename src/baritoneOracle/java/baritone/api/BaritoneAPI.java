package baritone.api;

public final class BaritoneAPI {
    private static final Settings SETTINGS = new Settings();

    private BaritoneAPI() {
    }

    public static Settings getSettings() {
        return SETTINGS;
    }

    public static IBaritoneProvider getProvider() {
        return Provider.INSTANCE;
    }

    private static final class Provider {
        private static final IBaritoneProvider INSTANCE = new baritone.BaritoneProvider();
    }
}
