package app.glaida.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class LicensesTest {
    private val folder = File("../licenses").listFiles()!!.toList()
    private val notices = File("../NOTICES")

    @Test fun `notices and the licenses folder name the same files`() {
        val named = Regex("""[\w+.-]+\.txt""").findAll(notices.readText()).map { it.value }.toSortedSet()
        assertEquals(folder.map { it.name }.toSortedSet(), named)
    }

    @Test fun `no word gets lost`() {
        fun words(s: String) = s.split(Regex("\\s+")).filter { it.isNotEmpty() }
        (folder + notices + File("../LICENSE")).forEach {
            assertEquals(it.name, words(it.readText()), reflow(it.readText()).flatMap(::words))
        }
    }

    @Test fun `wrapped lines are joined and lists are kept`() {
        val text = """
            |                    A TITLE
            |
            |Permission is hereby granted, free of charge, to any person obtaining
            |a copy of this software:
            |
            |* one
            |* two
        """.trimMargin()
        assertEquals(
            listOf("A TITLE", "Permission is hereby granted, free of charge, to any person obtaining a copy of this software:", "* one\n* two"),
            reflow(text),
        )
    }
}
