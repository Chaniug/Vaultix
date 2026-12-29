/*
 * Vaultix — data:kdbx（单测）
 * Copyright (C) 2026 Vaultix contributors
 *
 * Licensed under the GNU General Public License v3 (or later).
 */
package io.vaultix.data.kdbx

import app.keemobile.kotpass.constants.BasicField
import app.keemobile.kotpass.cryptography.EncryptedValue
import app.keemobile.kotpass.database.Credentials
import app.keemobile.kotpass.database.KeePassDatabase
import app.keemobile.kotpass.database.getEntry
import app.keemobile.kotpass.database.modifiers.modifyContent
import app.keemobile.kotpass.database.modifiers.modifyMeta
import app.keemobile.kotpass.models.Entry
import app.keemobile.kotpass.models.EntryFields
import app.keemobile.kotpass.models.EntryValue
import app.keemobile.kotpass.models.Meta
import app.keemobile.kotpass.models.CustomIcon
import com.google.common.truth.Truth.assertThat
import java.util.UUID
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * 内存与 `<History>` 封顶优化的行为等价与降耗验证：
 * 1. 历史快照按 `historyMaxItems` 封顶，不无限攒明文；
 * 2. 不可变树增量映射复用未改动条目实例，且映射值与全量映射完全相等；
 * 3. 单库锁库只清理孤儿自定义图标、保留其它已解锁库共享的图标；
 * 4. 按库会话版本流不被其它库改动唤醒。
 */
class KdbxMemorySmartTest {

    @Before
    fun setUp() {
        Kdbx.lockAll()
    }

    @After
    fun tearDown() {
        Kdbx.lockAll()
    }

    @Test
    fun `编辑超过默认历史条数时原生 History 被裁剪到上限且保留最新版`() = runBlocking {
        registerTwoVaultSessions(maxItems = 10)
        val uuid = UUID.randomUUID()
        var before = addEntry(VA, makeEntry(uuid, "v0"))

        repeat(EDITS_COUNT) { index ->
            val next = before.copy(title = "v${index + 1}")
            Kdbx.updateItem(VA, before = before, after = next, encodeImmediately = false).getOrThrow()
            before = next
        }

        val entry = KdbxSessionStore.get(VA)!!.database.getEntry { it.uuid == uuid }!!.second
        assertThat(entry.history).hasSize(MAX_DEFAULT_HISTORY)
        // 最新历史快照应是最后一次被覆盖前的内容（v14 的前一版 = v13）
        val lastHistoryTitle = entry.history.last().fields[BasicField.Title]?.content
        assertThat(lastHistoryTitle).isEqualTo("v${EDITS_COUNT - 1}")
        assertThat(Kdbx.contentOf(VA)?.items?.single { it.id == itemIdOf(uuid) }?.title).isEqualTo("v${EDITS_COUNT}")
    }

    @Test
    fun `historyMaxItems 为 0 时清空历史，为 -1 时不限制`() = runBlocking {
        val uuid = UUID.randomUUID()
        val db0 = baseDatabase(0).let { putOneEntry(it, makeEntry(uuid, "初版")) }
        val trimmed0 = KdbxHistoryTrimmer.trimToMetaLimit(db0)
        assertThat(trimmed0.content.group.entries.single().history).isEmpty()

        val dbUnlimited = baseDatabase(-1).let { putOneEntry(it, makeEntry(uuid, "初版")) }
        assertThat(KdbxHistoryTrimmer.trimToMetaLimit(dbUnlimited)).isSameInstanceAs(dbUnlimited)
    }

    @Test
    fun `未超限条目树在裁剪时原样返回同一实例零分配`() = runBlocking {
        val db = baseDatabase(10).let { putOneEntry(it, makeEntry(UUID.randomUUID(), "只有一版")) }
        assertThat(KdbxHistoryTrimmer.trimToMetaLimit(db)).isSameInstanceAs(db)
    }

    @Test
    fun `改一条目时未改动的条目复用旧实例且映射结果与全量映射完全相等`() = runBlocking {
        registerTwoVaultSessions(maxItems = 10)
        val idA = UUID.randomUUID()
        val idB = UUID.randomUUID()
        addEntry(VA, makeEntry(idA, "甲"))
        addEntry(VA, makeEntry(idB, "乙"))

        val beforeItems = Kdbx.contentOf(VA)!!.items.associateBy { it.id }
        val beforeB = beforeItems[itemIdOf(idB)]!!
        val aBefore = beforeItems[itemIdOf(idA)]!!

        Kdbx.updateItem(VA, before = aBefore, after = aBefore.copy(title = "甲改"), encodeImmediately = false)
            .getOrThrow()

        val afterItems = Kdbx.contentOf(VA)!!.items.associateBy { it.id }
        assertThat(afterItems[itemIdOf(idB)]).isSameInstanceAs(beforeB)
        assertThat(afterItems[itemIdOf(idA)]).isNotSameInstanceAs(aBefore)
        assertThat(afterItems[itemIdOf(idA)]?.title).isEqualTo("甲改")
        // 回归钉死：改「甲」绝不允许刷新「乙」的最后修改时间、也不许给「乙」塞 VPX_TIME_MS。
        val rawBAfter = KdbxSessionStore.get(VA)!!.database.getEntry { it.uuid == idB }!!.second
        assertThat(rawBAfter.fields[KdbxToolFields.TIME_MS]).isNull()
        assertThat(afterItems[itemIdOf(idB)]?.updatedAt).isEqualTo(beforeB.updatedAt)

        // 与直接对当前 kotpass 库全量新映射逐项相等（含 binaryNames）
        val freshMapped = KdbxSessionStore.get(VA)!!.database.toMappedContent()
        assertThat(KdbxSessionStore.get(VA)!!.content.items).isEqualTo(freshMapped.items)
        assertThat(KdbxSessionStore.get(VA)!!.content.binaryNames).isEqualTo(freshMapped.binaryNames)
    }

    @Test
    fun `单库锁库释放孤儿图标但保留其它已解锁库共享的图标`() = runBlocking {
        KdbxSessionStore.closeAll()
        KdbxCustomIconStore.clear()
        val iconOnlyA = UUID.randomUUID()
        val iconShared = UUID.randomUUID()
        val iconOnlyB = UUID.randomUUID()

        val dbA = baseDatabase(10).modifyMeta {
            copy(
                customIcons = mapOf(
                    iconOnlyA to CustomIcon(data = byteArrayOf(1, 2, 3), name = null, lastModified = null),
                    iconShared to CustomIcon(data = byteArrayOf(9, 9), name = null, lastModified = null),
                ),
            )
        }
        val dbB = baseDatabase(10).modifyMeta {
            copy(
                customIcons = mapOf(
                    iconShared to CustomIcon(data = byteArrayOf(9, 9), name = null, lastModified = null),
                    iconOnlyB to CustomIcon(data = byteArrayOf(4, 5), name = null, lastModified = null),
                ),
            )
        }
        KdbxSessionStore.put(VA, sessionOf(dbA))
        KdbxSessionStore.put(VB, sessionOf(dbB))
        assertThat(KdbxCustomIconStore.get(iconOnlyA.toString())).isNotNull()

        Kdbx.lock(VA)

        assertThat(KdbxCustomIconStore.get(iconOnlyA.toString())).isNull()
        assertThat(KdbxCustomIconStore.get(iconOnlyB.toString())).isNotNull()
        assertThat(KdbxCustomIconStore.get(iconShared.toString())).isNotNull()

        Kdbx.lock(VB)
        assertThat(KdbxCustomIconStore.get(iconShared.toString())).isNull()
        assertThat(KdbxCustomIconStore.get(iconOnlyB.toString())).isNull()
    }

    @Test
    fun `单库会话版本流在其它库编辑时不发射`() = runBlocking {
        registerTwoVaultSessions(maxItems = 10)
        val emissions = mutableListOf<Long>()
        val job = launch {
            Kdbx.vaultSessionRevision(VA).collect { emissions.add(it) }
        }
        try {
            kotlinx.coroutines.yield()
            val afterSubscribe = emissions.size
            // 编辑另一个库 VB：VA 的代次流不应有任何新发射
            val bDb = KdbxSessionStore.get(VB)!!.database
            KdbxSessionStore.put(VB, sessionOf(bDb))
            kotlinx.coroutines.yield()
            assertThat(emissions.size).isEqualTo(afterSubscribe)

            // 本库编辑：必须发射
            val aDb = KdbxSessionStore.get(VA)!!.database
            KdbxSessionStore.put(VA, sessionOf(aDb))
            kotlinx.coroutines.yield()
            assertThat(emissions.size).isEqualTo(afterSubscribe + 1)
        } finally {
            job.cancel()
        }
    }

    // ---------------------------------------------------------------- 夹具

    private fun sessionOf(database: KeePassDatabase) = KdbxSession(
        database = database,
        content = database.toMappedContent(),
        credentialLabel = "test",
        credentials = CREDENTIALS,
    )

    private fun registerTwoVaultSessions(maxItems: Int) {
        val dbA = putOneEntry(baseDatabase(maxItems), makeEntry(UUID.randomUUID(), "种子"))
        KdbxSessionStore.put(VA, sessionOf(dbA))
        KdbxSessionStore.put(VB, sessionOf(putOneEntry(baseDatabase(maxItems), makeEntry(UUID.randomUUID(), "B库"))))
    }

    private fun addEntry(vaultId: String, entry: Entry): io.vaultix.model.VaultItem {
        val db = KdbxSessionStore.get(vaultId)!!.database
        val root = db.content.group
        val newDb = db.modifyContent { copy(group = root.copy(entries = root.entries + entry)) }
        KdbxSessionStore.put(vaultId, sessionOf(newDb))
        val created = Kdbx.contentOf(vaultId)!!.items.single { it.id == itemIdOf(entry.uuid) }
        return created
    }

    private fun makeEntry(uuid: UUID, title: String) = Entry(
        uuid = uuid,
        fields = EntryFields(linkedMapOf<String, EntryValue>(BasicField.Title.key to EntryValue.Plain(title))),
    )

    private fun putOneEntry(db: KeePassDatabase, entry: Entry): KeePassDatabase =
        db.modifyContent { copy(group = group.copy(entries = listOf(entry))) }

    private fun baseDatabase(maxItems: Int): KeePassDatabase {
        val created = KeePassDatabase.Ver4x.create(
            rootName = "Root",
            meta = Meta(name = "Smart", historyMaxItems = maxItems),
            credentials = CREDENTIALS,
        )
        return created
    }

    private companion object {
        const val VA = "vault-smart-a"
        const val VB = "vault-smart-b"
        const val MAX_DEFAULT_HISTORY = 10
        const val EDITS_COUNT = 14
        val CREDENTIALS: Credentials = Credentials.from(EncryptedValue.fromString("pw"))
    }
}
