package com.android.tools.smali.dexlib2.analysis.util;

import java.util.function.Supplier;

/** 
 * Based on Guava's NonSerializableMemoizing Supplier. This implementation is thread safe.
 */
public class MemoizingSupplier<T> implements Supplier<T> {
    // Delegate will only be null when the value was successfuly computed
    private volatile Supplier<T> delegate;
    private T value;

    private MemoizingSupplier(Supplier<T> delegate) {
        if (delegate == null) {
            throw new NullPointerException("delegate == null");
        }
        this.delegate = delegate;
    }

    @Override
    public T get() {
        // Because Supplier is read-heavy, we use the "double-checked locking" pattern.
        if (delegate != null) {
            synchronized (this) {
                if (delegate != null) {
                    T t = delegate.get();
                    value = t;
                    delegate = null;
                }
            }
        }
        // This is safe because we checked `delegate.`
        return value;
    }

    public static <T extends Object> MemoizingSupplier<T> memoize(Supplier<T> delegate) {
        if (delegate instanceof MemoizingSupplier) {
            return (MemoizingSupplier<T>) delegate;
        }
        return new MemoizingSupplier<>(delegate);
    }
}
