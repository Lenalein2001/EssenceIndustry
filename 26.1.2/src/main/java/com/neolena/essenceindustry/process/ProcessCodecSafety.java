package com.neolena.essenceindustry.process;
import com.mojang.serialization.*;
import com.mojang.datafixers.util.Pair;
import java.util.stream.Stream;
final class ProcessCodecSafety {
    public static <A> Codec<A> safe(Codec<A> delegate) {
        return new Codec<>() {
            public <T> DataResult<Pair<A,T>> decode(DynamicOps<T> ops,T input) {
                try { return delegate.decode(ops,input); }
                catch(RuntimeException e) { return DataResult.error(() -> "Invalid process data: " + e.getMessage()); }
            }
            public <T> DataResult<T> encode(A value,DynamicOps<T> ops,T prefix) {
                try { return delegate.encode(value,ops,prefix); }
                catch(RuntimeException e) { return DataResult.error(() -> "Invalid process data: " + e.getMessage()); }
            }
        };
    }
    public static <A> MapCodec<A> safeMap(MapCodec<A> delegate) {
        return new MapCodec<>() {
            public <T> Stream<T> keys(DynamicOps<T> ops) { return delegate.keys(ops); }
            public <T> DataResult<A> decode(DynamicOps<T> ops,MapLike<T> input) {
                try { return delegate.decode(ops,input); }
                catch(RuntimeException e) { return DataResult.error(() -> "Invalid process recipe: " + e.getMessage()); }
            }
            public <T> RecordBuilder<T> encode(A value,DynamicOps<T> ops,RecordBuilder<T> prefix) {
                try { return delegate.encode(value,ops,prefix); }
                catch(RuntimeException e) { return prefix.withErrorsFrom(DataResult.error(() -> "Invalid process recipe: " + e.getMessage())); }
            }
        };
    }
}
