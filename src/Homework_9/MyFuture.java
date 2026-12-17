package Homework_9;

import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * <p>
 *     Future - контейнер для чтения результата асинхронных вычислений.
 * </p>
 * <p>
 *     Существует 3 состояния, из которых 2е и 3е являются конечными:
 *     <ul>
 *         <li>Результат неизвестен, вычисление не завершилось - результата нет</li>
 *         <li>Успех выполнения операции</li>
 *         <li>Провал при выполнении операции</li>
 *     </ul>
 * </p>
 * <p>
 *      Таким образом, Future - в первую очередь может быть или не быть.
 *      Если он есть, то либо успешный, либо проваленный.
 *      Что наводит на мысли о {@code Optional[FailOrSuccessResult[T]]}
 * </p>
 */
public interface MyFuture<T> {
    
    Optional<FutureResult<T>> value();
    
    default boolean isCompleted() {
        return value().isPresent();
    }
    
    T get() throws InterruptedException;
    
    void onComplete(Consumer<FutureResult<T>> callback, Executor executor);

    <R> MyFuture<R> map(Function<T, R> f, Executor executor);

    <R> MyFuture<R> flatMap(Function<T, MyFuture<R>> f, Executor executor);
}
