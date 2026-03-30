package com.example.module5task2

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PhotoViewModel(private val context: Context) : ViewModel() {

    private val _photos = MutableStateFlow<List<File>>(emptyList())
    val photos: StateFlow<List<File>> = _photos

    // Событие для показа Snackbar
    private val _snackbarEvent = MutableSharedFlow<String>()
    val snackbarEvent: SharedFlow<String> = _snackbarEvent

    // Временный Uri для съёмки камерой
    private var pendingPhotoFile: File? = null

    init {
        scanPhotos()
    }

    private fun getPhotosDir(): File {
        return File(
            context.getExternalFilesDir(Environment.DIRECTORY_PICTURES),
            ""
        ).also { it.mkdirs() }
    }

    // Сканирование папки — при запуске и после добавления фото
    private fun scanPhotos() {
        viewModelScope.launch(Dispatchers.IO) {
            val files = getPhotosDir()
                .listFiles { f -> f.extension.lowercase() in listOf("jpg", "jpeg") }
                ?.sortedByDescending { it.lastModified() }
                ?: emptyList()
            _photos.value = files
        }
    }

    // Создаём файл и Uri для камеры
    fun createPhotoUri(): Uri {
        val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val file = File(getPhotosDir(), "IMG_$timeStamp.jpg")
        pendingPhotoFile = file
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.provider",
            file
        )
    }

    // Вызывается после успешной съёмки
    fun onPhotoCaptured(success: Boolean) {
        if (success) {
            pendingPhotoFile?.let { file ->
                if (file.exists()) {
                    // Добавляем в начало списка без пересканирования
                    _photos.value = listOf(file) + _photos.value
                }
            }
        }
        pendingPhotoFile = null
    }

    // Экспорт фото в общую галерею через MediaStore
    fun exportToGallery(file: File) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val contentValues = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, file.name)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Module5Task2")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }

                val resolver = context.contentResolver
                val uri = resolver.insert(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    contentValues
                ) ?: return@launch

                resolver.openOutputStream(uri)?.use { output ->
                    file.inputStream().use { input -> input.copyTo(output) }
                }

                contentValues.clear()
                contentValues.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, contentValues, null, null)

                withContext(Dispatchers.Main) {
                    _snackbarEvent.emit("Фото добавлено в галерею")
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _snackbarEvent.emit("Ошибка экспорта: ${e.message}")
                }
            }
        }
    }
}

class PhotoViewModelFactory(private val context: Context) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        @Suppress("UNCHECKED_CAST")
        return PhotoViewModel(context) as T
    }
}