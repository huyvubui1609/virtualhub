package com.virtualhub.sdk.protocol

actual fun extractPlatformImage(bitmap: Any): RawArgbImage? {
    val clazz = bitmap.javaClass
    if (clazz.name != "android.graphics.Bitmap") return null
    val width = clazz.getMethod("getWidth").invoke(bitmap) as Int
    val height = clazz.getMethod("getHeight").invoke(bitmap) as Int
    val pixels = IntArray(width * height)
    clazz.getMethod(
        "getPixels",
        IntArray::class.java,
        Int::class.javaPrimitiveType,
        Int::class.javaPrimitiveType,
        Int::class.javaPrimitiveType,
        Int::class.javaPrimitiveType,
        Int::class.javaPrimitiveType,
        Int::class.javaPrimitiveType
    ).invoke(bitmap, pixels, 0, width, 0, 0, width, height)
    return RawArgbImage(width, height, pixels)
}
