package net.shiroha233.roadweaver.network;

import java.util.function.BiConsumer;
import java.util.function.Function;

/** Stand-in for the vanilla stream codec of newer versions, reduced to what RoadWeaver uses. */
public interface StreamCodec<B, V> {
    V decode(B buffer);

    void encode(B buffer, V value);

    static <B, V> StreamCodec<B, V> of(BiConsumer<B, V> encoder, Function<B, V> decoder) {
        return new StreamCodec<>() {
            @Override
            public V decode(B buffer) {
                return decoder.apply(buffer);
            }

            @Override
            public void encode(B buffer, V value) {
                encoder.accept(buffer, value);
            }
        };
    }

    static <B, V, T1> StreamCodec<B, V> composite(StreamCodec<? super B, T1> codec1, Function<V, T1> getter1,
                                                  Function<T1, V> factory) {
        return of((buffer, value) -> codec1.encode(buffer, getter1.apply(value)),
                buffer -> factory.apply(codec1.decode(buffer)));
    }

    static <B, V, T1, T2> StreamCodec<B, V> composite(StreamCodec<? super B, T1> codec1, Function<V, T1> getter1,
                                                      StreamCodec<? super B, T2> codec2, Function<V, T2> getter2,
                                                      BiFactory<T1, T2, V> factory) {
        return of((buffer, value) -> {
            codec1.encode(buffer, getter1.apply(value));
            codec2.encode(buffer, getter2.apply(value));
        }, buffer -> {
            T1 first = codec1.decode(buffer);
            T2 second = codec2.decode(buffer);
            return factory.apply(first, second);
        });
    }

    static <B, V, T1, T2, T3> StreamCodec<B, V> composite(StreamCodec<? super B, T1> codec1, Function<V, T1> getter1,
                                                          StreamCodec<? super B, T2> codec2, Function<V, T2> getter2,
                                                          StreamCodec<? super B, T3> codec3, Function<V, T3> getter3,
                                                          TriFactory<T1, T2, T3, V> factory) {
        return of((buffer, value) -> {
            codec1.encode(buffer, getter1.apply(value));
            codec2.encode(buffer, getter2.apply(value));
            codec3.encode(buffer, getter3.apply(value));
        }, buffer -> {
            T1 first = codec1.decode(buffer);
            T2 second = codec2.decode(buffer);
            T3 third = codec3.decode(buffer);
            return factory.apply(first, second, third);
        });
    }

    static <B, V, T1, T2, T3, T4> StreamCodec<B, V> composite(StreamCodec<? super B, T1> codec1, Function<V, T1> getter1,
                                                              StreamCodec<? super B, T2> codec2, Function<V, T2> getter2,
                                                              StreamCodec<? super B, T3> codec3, Function<V, T3> getter3,
                                                              StreamCodec<? super B, T4> codec4, Function<V, T4> getter4,
                                                              QuadFactory<T1, T2, T3, T4, V> factory) {
        return of((buffer, value) -> {
            codec1.encode(buffer, getter1.apply(value));
            codec2.encode(buffer, getter2.apply(value));
            codec3.encode(buffer, getter3.apply(value));
            codec4.encode(buffer, getter4.apply(value));
        }, buffer -> {
            T1 first = codec1.decode(buffer);
            T2 second = codec2.decode(buffer);
            T3 third = codec3.decode(buffer);
            T4 fourth = codec4.decode(buffer);
            return factory.apply(first, second, third, fourth);
        });
    }

    @FunctionalInterface
    interface BiFactory<T1, T2, R> {
        R apply(T1 first, T2 second);
    }

    @FunctionalInterface
    interface TriFactory<T1, T2, T3, R> {
        R apply(T1 first, T2 second, T3 third);
    }

    @FunctionalInterface
    interface QuadFactory<T1, T2, T3, T4, R> {
        R apply(T1 first, T2 second, T3 third, T4 fourth);
    }
}
