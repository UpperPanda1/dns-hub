// IPrivilegedService.aidl
package org.rafee_m.dnshub;

interface IPrivilegedService {
    boolean grantWriteSecureSettings(String packageName) = 1;

    // Called by Shizuku itself, by this number, when the app lets go of the service. Without it the process, which has the
    // rights of the ADB shell, would go on running. https://github.com/RikkaApps/Shizuku-API#userservice
    void destroy() = 16777114;
}
