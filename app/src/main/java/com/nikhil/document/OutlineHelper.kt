package com.nikhil.document

import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode
import java.lang.reflect.Method

object OutlineHelper {

    private val setNextSiblingMethod: Method? by lazy {
        try {
            val method = PDOutlineItem::class.java.getDeclaredMethod("setNextSibling", PDOutlineNode::class.java)
            method.isAccessible = true
            method
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private val setPreviousSiblingMethod: Method? by lazy {
        try {
            val method = PDOutlineItem::class.java.getDeclaredMethod("setPreviousSibling", PDOutlineNode::class.java)
            method.isAccessible = true
            method
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private val setFirstChildMethod: Method? by lazy {
        try {
            val method = PDOutlineNode::class.java.getDeclaredMethod("setFirstChild", PDOutlineNode::class.java)
            method.isAccessible = true
            method
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private val setLastChildMethod: Method? by lazy {
        try {
            val method = PDOutlineNode::class.java.getDeclaredMethod("setLastChild", PDOutlineNode::class.java)
            method.isAccessible = true
            method
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun setNextSibling(item: PDOutlineItem, next: PDOutlineNode?) {
        try {
            setNextSiblingMethod?.invoke(item, next)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun setPreviousSibling(item: PDOutlineItem, prev: PDOutlineNode?) {
        try {
            setPreviousSiblingMethod?.invoke(item, prev)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun setFirstChild(node: PDOutlineNode, child: PDOutlineNode?) {
        try {
            setFirstChildMethod?.invoke(node, child)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun setLastChild(node: PDOutlineNode, child: PDOutlineNode?) {
        try {
            setLastChildMethod?.invoke(node, child)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun removeChild(node: PDOutlineNode, title: String): Boolean {
        var current: PDOutlineItem? = node.firstChild
        while (current != null) {
            if (current.title == title) {
                val prev = current.previousSibling
                val next = current.nextSibling
                
                if (prev != null) {
                    setNextSibling(prev, next)
                } else {
                    setFirstChild(node, next)
                }
                
                if (next != null) {
                    setPreviousSibling(next, prev)
                } else {
                    setLastChild(node, prev)
                }
                
                return true
            }
            current = current.nextSibling
        }
        return false
    }

    fun moveUp(node: PDOutlineNode, title: String): Boolean {
        var current: PDOutlineItem? = node.firstChild
        while (current != null) {
            if (current.title == title) {
                val prev = current.previousSibling
                if (prev != null) {
                    val prevPrev = prev.previousSibling
                    val next = current.nextSibling
                    
                    // Fix current's links
                    setPreviousSibling(current, prevPrev)
                    setNextSibling(current, prev)
                    
                    // Fix prev's links
                    setPreviousSibling(prev, current)
                    setNextSibling(prev, next)
                    
                    // Fix prevPrev's next link
                    if (prevPrev != null) {
                        setNextSibling(prevPrev, current)
                    } else {
                        setFirstChild(node, current)
                    }
                    
                    // Fix next's prev link
                    if (next != null) {
                        setPreviousSibling(next, prev)
                    } else {
                        setLastChild(node, prev)
                    }
                    
                    return true
                }
                return false
            }
            current = current.nextSibling
        }
        return false
    }

    fun moveDown(node: PDOutlineNode, title: String): Boolean {
        var current: PDOutlineItem? = node.firstChild
        while (current != null) {
            if (current.title == title) {
                val next = current.nextSibling
                if (next != null) {
                    val prev = current.previousSibling
                    val nextNext = next.nextSibling
                    
                    // Fix next's links
                    setPreviousSibling(next, prev)
                    setNextSibling(next, current)
                    
                    // Fix current's links
                    setPreviousSibling(current, next)
                    setNextSibling(current, nextNext)
                    
                    // Fix prev's next link
                    if (prev != null) {
                        setNextSibling(prev, next)
                    } else {
                        setFirstChild(node, next)
                    }
                    
                    // Fix nextNext's prev link
                    if (nextNext != null) {
                        setPreviousSibling(nextNext, current)
                    } else {
                        setLastChild(node, current)
                    }
                    
                    return true
                }
                return false
            }
            current = current.nextSibling
        }
        return false
    }
}
