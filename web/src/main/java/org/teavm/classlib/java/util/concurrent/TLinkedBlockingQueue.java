package org.teavm.classlib.java.util.concurrent;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Iterator;
import java.util.Queue;

/**
 * The browser build runs one thread, so nothing ever blocks: this is a plain
 * deque behind the blocking queue API.
 */
public class TLinkedBlockingQueue<E> implements Queue<E> {

    private final ArrayDeque<E> items = new ArrayDeque<>();

    public TLinkedBlockingQueue() {
    }

    public TLinkedBlockingQueue(int capacity) {
    }

    public void put(E value) {
        items.add(value);
    }

    public E take() {
        return items.poll();
    }

    public boolean offer(E value, long timeout, java.util.concurrent.TimeUnit unit) {
        return items.offer(value);
    }

    public E poll(long timeout, java.util.concurrent.TimeUnit unit) {
        return items.poll();
    }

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
    public boolean containsAll(Collection<?> values) {
        return items.containsAll(values);
    }

    @Override
    public boolean addAll(Collection<? extends E> values) {
        return items.addAll(values);
    }

    @Override
    public boolean removeAll(Collection<?> values) {
        return items.removeAll(values);
    }

    @Override
    public boolean retainAll(Collection<?> values) {
        return items.retainAll(values);
    }

    @Override
    public void clear() {
        items.clear();
    }

    public int drainTo(Collection<? super E> target) {
        int moved = 0;
        E value;
        while ((value = items.poll()) != null) {
            target.add(value);
            moved++;
        }
        return moved;
    }
}
