package dev.benyamin.lethe.data.tags

object TagLibBridge {

    init {
        System.loadLibrary("taglib_jni")
    }

    external fun read(path: String): NativeTags?

    external fun write(path: String, tags: NativeTags): Boolean
}
