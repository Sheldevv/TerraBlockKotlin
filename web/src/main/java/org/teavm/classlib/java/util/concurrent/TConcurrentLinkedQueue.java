package org.teavm.classlib.java.util.concurrent;

import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.Queue;

/**
 * Single-threaded stand-in for the JDK queue. The browser runs the game on one
 * thread, so a plain deque has the same observable behaviour.
 */
public class TConcurrentLinkedQueue<E> implements Queue<E> {

    private final ArrayDeque<E> items = new ArrayDeque<>();

    @Override
    public boolean add(E value) {
        return items.add(value);
    }

    @Override
    public boolean offer(E value) {
        return items.offer(value);
    }

    @Override
    public E remove() {
        return items.remove();
    }

    @Override
    public E poll() {
        return items.poll();
    }

    @Override
    public E element() {
        return items.element();
    }

    @Override
    public E peek() {
        return items.peek();
    }

    @Override
    public int size() {
        return items.size();
    }

    @Override
    public boolean isEmpty() {
        return items.isEmpty();
    }

    @Override
    public boolean contains(Object value) {
        return items.contains(value);
    }

    @Override
    public Iterator<E> iterator() {
        return items.iterator();
    }

    @Override
    public Object[] toArray() {
        return items.toArray();
    }

    @Override
    public <T> T[] toArray(T[] array) {
        return items.toArray(array);
    }

    @Override
    public boolean remove(Object value) {
        return items.remove(value);
    }

    @Override
    public boolean containsAll(java.util.Collection<?> values) {
        return items.containsAll(values);
    }

    @Override
    public boolean addAll(java.util.Collection<? extends E> values) {
        return items.addAll(values);
    }

    @Override
    public boolean removeAll(java.util.Collection<?> values) {
        return items.removeAll(values);
    }

    @Override
    public boolean retainAll(java.util.Collection<?> values) {
        return items.retainAll(values);
    }

    @Override
    public void clear() {
        items.clear();
    }
}
