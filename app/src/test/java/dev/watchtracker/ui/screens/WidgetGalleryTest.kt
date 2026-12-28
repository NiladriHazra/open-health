package dev.watchtracker.ui.screens

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class WidgetGalleryTest {
    @Test fun pairedAndFullWidthRowsFillFourCellsWithoutStretching() {
        WidgetGroup.entries.forEach { group ->
            assertTrue(group.label, group.rows.any { it.size == 2 })
            assertTrue(group.label, group.rows.any { it.size == 1 })
            group.rows.forEach { row ->
                assertEquals(row.toString(), 4, row.sumOf { it.size.columns })
                assertEquals(row.toString(), 1, row.map { it.size.height }.distinct().size)
                if (row.size == 2) row.forEach { assertEquals(GallerySize.SQUARE, it.size) }
            }
        }
    }

    @Test fun defaultPreviewSizesMatchActualLauncherProviders() {
        val xml = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        val receivers = xml.parse(File("src/main/AndroidManifest.xml")).getElementsByTagName("receiver")
        GalleryWidget.entries.forEach { tile ->
            val receiver = (0 until receivers.length).map { receivers.item(it) as Element }
                .single { it.getAttribute("android:name") == ".widget.${tile.receiver.simpleName}" }
            val metadata = receiver.getElementsByTagName("meta-data")
            val provider = (0 until metadata.length).map { metadata.item(it) as Element }
                .single { it.getAttribute("android:name") == "android.appwidget.provider" }
            val resource = provider.getAttribute("android:resource").removePrefix("@xml/")
            val spec = xml.parse(File("src/main/res/xml/$resource.xml")).documentElement
            assertEquals(tile.title, spec.getAttribute("android:targetCellWidth").toInt(), tile.size.columns)
            assertEquals(tile.title, spec.getAttribute("android:targetCellHeight").toInt(), tile.size.rows)
            if (tile.size != GallerySize.WIDE) {
                val axis = if (tile.size == GallerySize.STRIP) "vertical" else "horizontal"
                assertTrue(tile.title, axis in spec.getAttribute("android:resizeMode"))
            }
        }
    }

    @Test fun everyLauncherWidgetAppearsExactlyOnce() {
        val manifest = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/AndroidManifest.xml"))
        val receivers = manifest.getElementsByTagName("receiver")
        val providers = (0 until receivers.length).map { receivers.item(it).attributes.getNamedItem("android:name").nodeValue }
            .filter { it.startsWith(".widget.") && it.endsWith("WidgetReceiver") }
            .map { it.substringAfterLast('.') }
        assertEquals(providers.sorted(), GalleryWidget.entries.map { it.receiver.simpleName }.sorted())
    }
}
