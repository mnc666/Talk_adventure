package com.englishwei.app

import android.graphics.Bitmap
import android.graphics.Color
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.englishwei.app.data.*
import com.englishwei.app.domain.*
import com.englishwei.app.image.Point
import com.englishwei.app.image.maskedBitmap
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class StorageAndMaskTest {
    @Test fun onlyPixelsInsideOutlineSurvive() {
        val source = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.RED)
        val output = maskedBitmap(source, listOf(Point(50f, 10f), Point(90f, 50f),
            Point(50f, 90f), Point(10f, 50f)))
        assertEquals(80, output.width)
        assertEquals(Color.RED, output.getPixel(40, 40))
        for (x in listOf(0, 79)) for (y in listOf(0, 79))
            assertEquals(Color.WHITE, output.getPixel(x, y))
    }

    @Test fun draftAndOrderSurviveReopenAndProgressIsSharedOnlyBySense() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "test-${UUID.randomUUID()}.db"
        fun open() = Room.databaseBuilder(context, EnglishDatabase::class.java, name).build()
        val bank = Choice(Kind.WORD, 0, 4, "Bank", "bank", "noun", "银行", "financial-institution")
        val group = Choice(Kind.PHRASE, 0, 9, "Bank card", "bank card", "noun", "银行卡", "debit-card")
        val desc = Description("Bank card.", "银行卡。", listOf(bank, group))
        var db = open()
        try {
            db.store().apply {
                draft(MediaAsset("a", "a.jpg", 1), Level.BASIC)
                applyDescription("a", desc)
                toggleChoice("a", group.key)
                toggleChoice("a", bank.key)
            }
            db.close()
            db = open()
            db.store().apply {
                assertEquals(listOf(group, bank), get("a")!!.selection())
                save("a")
                save("a")
                assertEquals(2, fresh().first())
                for (id in listOf("b", "c")) {
                    draft(MediaAsset(id, "$id.jpg", 1), Level.INTERMEDIATE)
                    val choice = if (id == "b") bank else bank.copy(gloss = "河岸", senseKey = "river-edge")
                    applyDescription(id, Description("Bank.", choice.gloss, listOf(choice)))
                    toggleChoice(id, bank.key)
                    save(id)
                }
                assertEquals(3, fresh().first())
                draft(MediaAsset("d", "d.jpg", 1), Level.BASIC)
                applyDescription("d", desc)
                save("d")
                assertEquals(Step.READ, get("d")!!.step)
                assertEquals(3, fresh().first())
                assertEquals(4, history().first().size)
            }
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
        Unit
    }
}
