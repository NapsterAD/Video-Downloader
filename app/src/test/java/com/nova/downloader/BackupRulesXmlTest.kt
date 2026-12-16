package com.nova.downloader

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Verifies Auto Backup and Device Transfer exclusion rules keep DataStore
 * settings, Room databases, and vault directories off cloud/transfer backups.
 */
class BackupRulesXmlTest {

    private fun resolveXml(name: String): File {
        val candidates = listOf(
            File("src/main/res/xml/$name"),
            File("app/src/main/res/xml/$name")
        )
        return candidates.first { it.isFile }
    }

    @Test
    fun `backup_rules excludes datastore nova_db and vault directories`() {
        val text = resolveXml("backup_rules.xml").readText()
        assertTrue(text.contains("""<exclude domain="database" path="nova.db" />"""))
        assertTrue(text.contains("""<exclude domain="file" path="vault/" />"""))
        assertTrue(text.contains("""<exclude domain="file" path="vault_journals/" />"""))
        assertTrue(text.contains("""<exclude domain="file" path="datastore/" />"""))
    }

    @Test
    fun `data_extraction_rules excludes datastore nova_db and vault in both sections`() {
        val text = resolveXml("data_extraction_rules.xml").readText()
        val datastoreCount = Regex("""<exclude domain="file" path="datastore/" />""").findAll(text).count()
        val vaultCount = Regex("""<exclude domain="file" path="vault/" />""").findAll(text).count()
        assertTrue(datastoreCount >= 2)
        assertTrue(vaultCount >= 2)
    }
}
