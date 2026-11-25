package kr.ac.ssu.learningschedule.verification

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element

/** Static resource policy, not a claim that an OEM backup/transfer was executed. */
class BackupExclusionPolicyTest {
    private val androidNamespace = "http://schemas.android.com/apk/res/android"
    private val source = File("src/main").takeIf { it.isDirectory } ?: File("app/src/main")
    private val domains = setOf("root", "file", "database", "sharedpref", "external",
        "device_root", "device_file", "device_database", "device_sharedpref")

    @Test fun manifestDisablesBackupAndReferencesBothVersionedPolicies() {
        val application = xml(source.resolve("AndroidManifest.xml"))
            .getElementsByTagName("application").item(0) as Element
        assertEquals("false", application.getAttributeNS(androidNamespace, "allowBackup"))
        assertEquals("full-backup-content", resource(application, "fullBackupContent").tagName)
        assertEquals("data-extraction-rules", resource(application, "dataExtractionRules").tagName)
    }

    @Test fun legacyPolicyExcludesEverySeparatelyTraversedStorageDomain() {
        val application = xml(source.resolve("AndroidManifest.xml"))
            .getElementsByTagName("application").item(0) as Element
        assertAllExcluded(resource(application, "fullBackupContent"))
    }

    @Test fun cloudAndDeviceTransferEachExcludeEveryStorageDomain() {
        val application = xml(source.resolve("AndroidManifest.xml"))
            .getElementsByTagName("application").item(0) as Element
        val policy = resource(application, "dataExtractionRules")
        for (mode in listOf("cloud-backup", "device-transfer")) {
            val sections = policy.getElementsByTagName(mode)
            assertEquals("Exactly one $mode policy is required", 1, sections.length)
            assertAllExcluded(sections.item(0) as Element)
        }
    }

    private fun assertAllExcluded(policy: Element) {
        assertEquals("A deny-all policy must not add inclusions", 0,
            policy.getElementsByTagName("include").length)
        val exclusions = policy.getElementsByTagName("exclude")
        val covered = (0 until exclusions.length).mapNotNull { index ->
            val rule = exclusions.item(index) as Element
            if (rule.getAttribute("path") in setOf(".", "./")) rule.getAttribute("domain") else null
        }.toSet()
        assertEquals("Root traversal exclusions do not substitute for file/database/preferences domains",
            domains, covered)
    }

    private fun resource(application: Element, attribute: String): Element {
        val reference = application.getAttributeNS(androidNamespace, attribute)
        assertTrue("Policy must reference a local XML resource", reference.matches(Regex("@xml/[a-z0-9_]+")))
        return xml(source.resolve("res/xml/${reference.removePrefix("@xml/")}.xml"))
    }

    private fun xml(file: File): Element = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
    }.newDocumentBuilder().parse(file).documentElement
}
