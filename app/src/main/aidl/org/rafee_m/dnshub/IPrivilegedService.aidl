// IPrivilegedService.aidl
package org.rafee_m.dnshub;

// Declare any non-default types here with import statements

interface IPrivilegedService {
    boolean grantWriteSecureSettings(String packageName);
}