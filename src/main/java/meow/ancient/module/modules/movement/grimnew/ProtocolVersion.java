package meow.ancient.module.modules.movement.grimnew;

import java.lang.reflect.Method;
import net.minecraft.SharedConstants;

final class ProtocolVersion {
    private static final VersionAccess versionAccess = VersionAccess.find();

    private ProtocolVersion() {
    }

    static int current() {
        int nativeVersion = SharedConstants.getCurrentVersion().protocolVersion();
        return versionAccess != null ? versionAccess.currentOr(nativeVersion) : nativeVersion;
    }

    private record VersionAccess(Method apiMethod, Method targetVersionMethod, Method versionMethod) {
        private static VersionAccess find() {
            try {
                Method apiMethod = Class.forName("com.viaversion.viafabricplus.ViaFabricPlus").getMethod("api");
                Method targetVersionMethod = apiMethod.getReturnType().getMethod("targetVersion");
                Method versionMethod = targetVersionMethod.getReturnType().getMethod("getVersion");
                return new VersionAccess(apiMethod, targetVersionMethod, versionMethod);
            } catch (ReflectiveOperationException exception) {
                return null;
            }
        }

        private int currentOr(int fallbackVersion) {
            try {
                return (Integer) versionMethod.invoke(targetVersionMethod.invoke(apiMethod.invoke(null)));
            } catch (ReflectiveOperationException exception) {
                return fallbackVersion;
            }
        }
    }
}
