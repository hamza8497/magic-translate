package com.garments.magictranslate

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

data class ScreenTextBlock(val text: String, val bounds: Rect)

class ScreenTextAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile
        var visibleBlocks: List<ScreenTextBlock> = emptyList()

        @Volatile
        var activeInputNode: AccessibilityNodeInfo? = null

        @Volatile
        var activeInputBounds: Rect? = null

        fun getEditableText(): String {
            return activeInputNode?.text?.toString()?.trim() ?: ""
        }

        fun setEditableText(newText: String): Boolean {
            val node = activeInputNode ?: return false
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, newText)
            }
            return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val root = rootInActiveWindow ?: return
        val list = mutableListOf<ScreenTextBlock>()
        activeInputNode = null
        activeInputBounds = null
        collectBlocks(root, list)
        if (list.isNotEmpty()) {
            visibleBlocks = list
        }
    }

    private fun collectBlocks(node: AccessibilityNodeInfo, list: MutableList<ScreenTextBlock>) {
        if (node.isEditable) {
            activeInputNode = node
            val r = Rect()
            node.getBoundsInScreen(r)
            activeInputBounds = r
        } else {
            val txt = node.text?.toString()?.trim()
            if (!txt.isNullOrEmpty() && txt.length >= 2) {
                val rect = Rect()
                node.getBoundsInScreen(rect)
                if (rect.width() > 40 && rect.height() > 20) {
                    list.add(ScreenTextBlock(txt, rect))
                }
            }
        }
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { collectBlocks(it, list) }
        }
    }

    override fun onInterrupt() {}
}
