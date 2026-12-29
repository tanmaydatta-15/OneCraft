package com.tanmaydatta.onecraft.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object Welcome {
    private val _showRequested = MutableStateFlow(false)
    val showRequested: StateFlow<Boolean> = _showRequested.asStateFlow()

    fun showAgain() {
        _showRequested.value = true
    }

    fun consumeRequest() {
        _showRequested.value = false
    }
}

object Usage {
    fun consentChanged(@Suppress("UNUSED_PARAMETER") enabled: Boolean) = Unit
}
