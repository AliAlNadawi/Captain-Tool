package com.android.tools.smali.util;

import java.util.Iterator;
import java.util.function.Function;

/**
 * An iterator that will return the results of applying {@code transformFunction} to each element of
 * {@code backingIterator}.
 * <p>
 * The returned iterator supports {@code remove()} if {@code backingIterator} does.
 */
public class TransformedIterator<F extends Object, T extends Object>
        implements Iterator<T> {
    final Iterator<? extends F> backingIterator;
    final Function<F, T> transformFunction;

    public TransformedIterator(Iterable<? extends F> backingIterable,
            Function<F, T> transformFunction) {
        this.backingIterator = backingIterable.iterator();
        this.transformFunction = transformFunction;
    }

    public TransformedIterator(Iterator<? extends F> backingIterator,
            Function<F, T> transformFunction) {
        this.backingIterator = backingIterator;
        this.transformFunction = transformFunction;
    }

    @Override
    public final boolean hasNext() {
        return backingIterator.hasNext();
    }

    @Override
    public final T next() {
        return transformFunction.apply(backingIterator.next());
    }

    @Override
    public final void remove() {
        backingIterator.remove();
    }
}
