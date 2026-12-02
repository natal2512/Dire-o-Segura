package br.com.direcaosegura

import androidx.camera.core.Preview
import kotlinx.coroutines.flow.MutableStateFlow

/** Estado compartilhado entre o serviço de gravação e a interface. */
object RecorderState {
    val recording = MutableStateFlow(false)
    val elapsed = MutableStateFlow(0L)
    val message = MutableStateFlow("")
    val bytes = MutableStateFlow(0L)
    val voice = MutableStateFlow("")
    @Volatile var currentPaths: Set<String> = emptySet()
    var previewListener: ((Preview.SurfaceProvider?) -> Unit)? = null
    var previewProvider: Preview.SurfaceProvider? = null
        private set

    fun setPreview(p: Preview.SurfaceProvider?) {
        previewProvider = p
        previewListener?.invoke(p)
    }
}
