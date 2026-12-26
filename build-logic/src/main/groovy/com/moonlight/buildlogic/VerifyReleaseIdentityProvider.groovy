package com.moonlight.buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/** Fail the release gate if R8 breaks the first-run JCA service lookup. */
abstract class VerifyReleaseIdentityProvider extends DefaultTask {
    @InputFile
    @PathSensitive(PathSensitivity.NONE)
    abstract RegularFileProperty getMappingFile()

    @TaskAction
    void verifyProvider() {
        String factory = 'org.bouncycastle.jcajce.provider.asymmetric.x509.CertificateFactory'
        String entry = factory + ' -> ' + factory + ':'
        boolean found = mappingFile.get().asFile.withReader('UTF-8') { reader ->
            String line
            while ((line = reader.readLine()) != null) {
                if (line == entry) return true
            }
            return false
        }
        if (!found) {
            throw new GradleException("The Release X.509 factory was renamed or removed: " + factory)
        }
    }
}
