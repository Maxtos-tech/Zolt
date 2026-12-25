package com.maxtos.zolt.skills

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SkillZipPolicyTest {
    @Test fun normalizesWindowsSeparators() {
        assertEquals("skill/docs/guide.md", SkillZipPolicy.normalizeEntryName("skill\\docs\\guide.md"))
    }

    @Test fun acceptsSafeNestedSkillPaths() {
        assertEquals("package/SKILL.md", SkillZipPolicy.normalizeEntryName("package/SKILL.md"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsParentTraversal() {
        SkillZipPolicy.normalizeEntryName("package/../../outside.txt")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsAbsolutePaths() {
        SkillZipPolicy.normalizeEntryName("/storage/emulated/0/skill/SKILL.md")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsWindowsDrivePaths() {
        SkillZipPolicy.normalizeEntryName("C:\\temp\\SKILL.md")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsEmptyPathSegments() {
        SkillZipPolicy.normalizeEntryName("package//SKILL.md")
    }

    @Test fun permitsOnlyInertReferenceFormats() {
        assertTrue(SkillZipPolicy.isInstallableReferenceFile("SKILL.md"))
        assertTrue(SkillZipPolicy.isInstallableReferenceFile("references/guide.txt"))
        assertTrue(SkillZipPolicy.isInstallableReferenceFile("config/settings.yaml"))
        assertFalse(SkillZipPolicy.isInstallableReferenceFile("scripts/install.sh"))
        assertFalse(SkillZipPolicy.isInstallableReferenceFile("bin/helper.apk"))
        assertFalse(SkillZipPolicy.isInstallableReferenceFile("payload.exe"))
    }
}
