package com.kleu.figurinhas

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    MainScreen()
                }
            }
        }
    }
}

@Composable
fun MainScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var pack by remember { mutableStateOf(StickerStore.load(context)) }
    var name by remember { mutableStateOf(pack.name) }
    var busy by remember { mutableStateOf(false) }

    val pickImages = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(10)
    ) { uris ->
        if (uris.isNotEmpty()) {
            busy = true
            scope.launch {
                var failed = 0
                withContext(Dispatchers.IO) {
                    for (uri in uris) {
                        if (StickerStore.load(context).stickers.size >= StickerStore.MAX) break
                        if (!StickerStore.addSticker(context, uri)) failed++
                    }
                }
                pack = StickerStore.load(context)
                busy = false
                if (failed > 0) {
                    Toast.makeText(context, "$failed imagem(ns) não puderam ser convertidas", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val addToWhatsApp = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != Activity.RESULT_OK) {
            val err = result.data?.getStringExtra("validation_error")
            if (err != null) {
                Toast.makeText(context, "WhatsApp: $err", Toast.LENGTH_LONG).show()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Figurinhas", style = MaterialTheme.typography.headlineMedium)

        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(40) },
            label = { Text("Nome do pacote") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Text("${pack.stickers.size}/${StickerStore.MAX} figurinhas (mínimo ${StickerStore.MIN})")

        OutlinedButton(
            enabled = !busy && pack.stickers.size < StickerStore.MAX,
            onClick = {
                pickImages.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (busy) "Convertendo..." else "Adicionar imagens") }

        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(pack.stickers) { fileName ->
                Box(
                    modifier = Modifier
                        .aspectRatio(1f)
                        .background(Color(0xFFEEEEEE))
                ) {
                    AsyncImage(
                        model = File(StickerStore.dir(context), fileName),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Text(
                        "✕",
                        color = Color.Red,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .clickable {
                                StickerStore.removeSticker(context, fileName)
                                pack = StickerStore.load(context)
                            }
                            .padding(8.dp),
                    )
                }
            }
        }

        Button(
            enabled = !busy && pack.stickers.size >= StickerStore.MIN,
            onClick = {
                val finalName = name.trim().ifEmpty { "Minhas figurinhas" }
                StickerStore.rename(context, finalName)
                pack = StickerStore.load(context)

                val intent = Intent("com.whatsapp.intent.action.ENABLE_STICKER_PACK").apply {
                    putExtra("sticker_pack_id", StickerStore.PACK_ID)
                    putExtra("sticker_pack_authority", context.packageName + ".stickers")
                    putExtra("sticker_pack_name", finalName)
                }
                try {
                    addToWhatsApp.launch(intent)
                } catch (e: ActivityNotFoundException) {
                    Toast.makeText(
                        context,
                        "WhatsApp não encontrado ou desatualizado",
                        Toast.LENGTH_LONG
                    ).show()
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Adicionar ao WhatsApp") }
    }
}
