package com.krishimitra

import android.view.View
import androidx.fragment.app.Fragment
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

/**
 * Fragment Lifecycle Manager
 * Prevents memory leaks and null pointer exceptions from premature view access
 */
abstract class SafeFragment : Fragment(), DefaultLifecycleObserver {

    private var _isViewCreated = false
    protected val isViewAlive: Boolean
        get() = _isViewCreated && isAdded && !isRemoving

    override fun onViewCreated(view: View, savedInstanceState: android.os.Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _isViewCreated = true
        lifecycle.addObserver(this)
    }

    override fun onDestroyView() {
        _isViewCreated = false
        lifecycle.removeObserver(this)
        cleanupResources()
        super.onDestroyView()
    }

    /**
     * Override this to clean up resources
     */
    protected open fun cleanupResources() {}

    /**
     * Safe view finder that checks if view is still alive
     */
    protected inline fun <reified T : View> findView(id: Int): T? {
        return if (isViewAlive) view?.findViewById(id) else null
    }

    /**
     * Safe coroutine launcher that checks lifecycle
     */
    protected fun safeCall(block: () -> Unit) {
        if (isViewAlive) block()
    }
}