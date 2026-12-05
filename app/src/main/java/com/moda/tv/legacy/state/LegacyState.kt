package com.moda.tv.legacy.state

import java.util.concurrent.CopyOnWriteArrayList
import kotlin.reflect.KProperty

/**
 * 4.4 分支专用：一个「不依赖 Compose」的最小可观察状态集。
 *
 * 为什么需要它：TvViewModel（2100 行）把 UI 状态写成了 Compose 的
 * `mutableStateOf / mutableStateListOf / mutableStateMapOf + by` 委托。这套委托语法本身
 * 和 Compose 无关，只是四个 kotlin 运算符/函数而已。只要提供一个同名同签名的替代实现，
 * 把 import 从 `androidx.compose.runtime.*` 换到本包，整个 ViewModel 就能零改动地
 * 在 View 体系里复用——不必重写那 2100 行业务逻辑（loadHome/黑名单/历史落盘/片头片尾…）。
 *
 * 语义取舍：
 * - 写状态时通知 [LegacyStateBus] 的订阅者（View 层注册一个 render() 即可），
 *   比 Compose 的细粒度重组粗，但 View 体系本来就是「改状态→整屏 render」。
 * - 相等值不重复通知（与原 State 的相等性跳过一致），避免无谓重绘。
 */
object LegacyStateBus {
    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    fun notifyChanged() {
        // 某个订阅者的 render 抛异常不能连累其它订阅者，也不能把写状态的调用点带崩
        for (l in listeners) runCatching { l() }
    }
}

class LegacyMutableState<T>(initial: T) {
    private var current: T = initial

    var value: T
        get() = current
        set(v) {
            if (current != v) {
                current = v
                LegacyStateBus.notifyChanged()
            }
        }
}

operator fun <T> LegacyMutableState<T>.getValue(thisRef: Any?, property: KProperty<*>): T = value
operator fun <T> LegacyMutableState<T>.setValue(thisRef: Any?, property: KProperty<*>, newValue: T) {
    value = newValue
}

fun <T> mutableStateOf(value: T): LegacyMutableState<T> = LegacyMutableState(value)

/**
 * `mutableStateListOf` 的等价物：一个会通知的 MutableList。
 * ViewModel 里只把它当栈用（add/remove/clear、lastOrNull、size），这里完整实现 MutableList。
 */
class LegacyMutableList<T>(initial: Collection<T> = emptyList()) : MutableList<T> {
    private val backing = ArrayList<T>(initial)

    override val size: Int get() = backing.size
    override fun isEmpty(): Boolean = backing.isEmpty()
    override fun contains(element: T): Boolean = backing.contains(element)
    override fun containsAll(elements: Collection<T>): Boolean = backing.containsAll(elements)
    override fun get(index: Int): T = backing[index]
    override fun indexOf(element: T): Int = backing.indexOf(element)
    override fun lastIndexOf(element: T): Int = backing.lastIndexOf(element)
    override fun iterator(): MutableIterator<T> = NotifyingIterator(backing.iterator())
    override fun listIterator(): MutableListIterator<T> = NotifyingListIterator(backing.listIterator())
    override fun listIterator(index: Int): MutableListIterator<T> = NotifyingListIterator(backing.listIterator(index))
    override fun subList(fromIndex: Int, toIndex: Int): MutableList<T> = backing.subList(fromIndex, toIndex)
    override fun add(element: T): Boolean { val r = backing.add(element); notifyIf(r); return r }
    override fun add(index: Int, element: T) { backing.add(index, element); LegacyStateBus.notifyChanged() }
    override fun addAll(elements: Collection<T>): Boolean { val r = backing.addAll(elements); notifyIf(r); return r }
    override fun addAll(index: Int, elements: Collection<T>): Boolean { val r = backing.addAll(index, elements); notifyIf(r); return r }
    override fun remove(element: T): Boolean { val r = backing.remove(element); notifyIf(r); return r }
    override fun removeAt(index: Int): T { val r = backing.removeAt(index); LegacyStateBus.notifyChanged(); return r }
    override fun clear() { if (backing.isNotEmpty()) { backing.clear(); LegacyStateBus.notifyChanged() } }
    override fun set(index: Int, element: T): T { val old = backing.set(index, element); LegacyStateBus.notifyChanged(); return old }
    override fun removeAll(elements: Collection<T>): Boolean { val r = backing.removeAll(elements); notifyIf(r); return r }
    override fun retainAll(elements: Collection<T>): Boolean { val r = backing.retainAll(elements); notifyIf(r); return r }

    private fun notifyIf(changed: Boolean) { if (changed) LegacyStateBus.notifyChanged() }

    private inner class NotifyingIterator(private val it: MutableIterator<T>) : MutableIterator<T> {
        override fun hasNext(): Boolean = it.hasNext()
        override fun next(): T = it.next()
        override fun remove() { it.remove(); LegacyStateBus.notifyChanged() }
    }

    private inner class NotifyingListIterator(private val it: MutableListIterator<T>) : MutableListIterator<T> {
        override fun hasNext(): Boolean = it.hasNext()
        override fun next(): T = it.next()
        override fun hasPrevious(): Boolean = it.hasPrevious()
        override fun previous(): T = it.previous()
        override fun nextIndex(): Int = it.nextIndex()
        override fun previousIndex(): Int = it.previousIndex()
        override fun remove() { it.remove(); LegacyStateBus.notifyChanged() }
        override fun set(element: T) { it.set(element); LegacyStateBus.notifyChanged() }
        override fun add(element: T) { it.add(element); LegacyStateBus.notifyChanged() }
    }
}

fun <T> mutableStateListOf(vararg elements: T): LegacyMutableList<T> = LegacyMutableList(elements.toList())

/**
 * `mutableStateMapOf` 的等价物：会通知的 MutableMap。
 */
class LegacyMutableMap<K, V> : MutableMap<K, V> {
    private val backing = LinkedHashMap<K, V>()

    override val size: Int get() = backing.size
    override fun isEmpty(): Boolean = backing.isEmpty()
    override fun containsKey(key: K): Boolean = backing.containsKey(key)
    override fun containsValue(value: V): Boolean = backing.containsValue(value)
    override fun get(key: K): V? = backing[key]
    override val keys: MutableSet<K> get() = backing.keys
    override val values: MutableCollection<V> get() = backing.values
    override val entries: MutableSet<MutableMap.MutableEntry<K, V>> get() = backing.entries
    override fun put(key: K, value: V): V? { val old = backing.put(key, value); LegacyStateBus.notifyChanged(); return old }
    override fun putAll(from: Map<out K, V>) { backing.putAll(from); LegacyStateBus.notifyChanged() }
    override fun remove(key: K): V? { val old = backing.remove(key); if (old != null) LegacyStateBus.notifyChanged(); return old }
    override fun clear() { if (backing.isNotEmpty()) { backing.clear(); LegacyStateBus.notifyChanged() } }
}

fun <K, V> mutableStateMapOf(): LegacyMutableMap<K, V> = LegacyMutableMap()
