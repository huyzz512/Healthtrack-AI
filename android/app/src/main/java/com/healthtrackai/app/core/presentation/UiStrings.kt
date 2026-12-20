package com.healthtrackai.app.core.presentation

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes

/** Presentation text resolver. ViewModels receive this interface, never an Android Context. */
interface UiStrings {
    fun get(@StringRes id: Int, vararg args: Any): String
    fun quantity(@PluralsRes id: Int, count: Int, vararg args: Any): String
}

class AndroidUiStrings(context: Context) : UiStrings {
    private val resources = context.resources
    override fun get(id: Int, vararg args: Any): String = resources.getString(id, *args)
    override fun quantity(id: Int, count: Int, vararg args: Any): String =
        resources.getQuantityString(id, count, *args)
}
