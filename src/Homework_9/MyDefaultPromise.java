package Homework_9;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

public class MyDefaultPromise<T> implements MyPromise<T>, MyFuture<T> {
    
    /**
     * Потокобезопасное изменение ссылки на объект
     */
    private final AtomicReference<FutureResult<T>> atomicRef = new AtomicReference<>();
    
    /**
     * Список действий, которые необходимо предпринять когда увидим результат.
     * Зарегистрировать callback можно через onComplete
     */
    private final List<Consumer<FutureResult<T>>> callbacks = new ArrayList<>();
    
    
    @Override
    public boolean tryComplete(FutureResult<T> result) {
        Objects.requireNonNull(result);
        List<Consumer<FutureResult<T>>> pending;
        
        synchronized (this) {
            // Если Future не пуст - его уже заняли.
            // Promise завершается один раз, но результат Future можно читать многократно.
            if (!atomicRef.compareAndSet(null, result)) {
                return false;
            }
            
            // Future всё-таки выставили первыми.
            // Значит забираем все коллбэки на выполнение
            pending = List.copyOf(callbacks);
            callbacks.clear();
            
            // Есть потоки, которые встали на wait в get().
            // Будим, ведь теперь во Future есть что читать
            this.notifyAll();
        }
        
        // выполняем все коллбэки
        pending.forEach(callback -> callback.accept(result));
        return true;
    }
    
    @Override
    public T get() throws InterruptedException {
        // get - блокирующая операция, т.е. мы виснем
        // до получения результата
        synchronized (this) {
            while (atomicRef.get() == null) {
                this.wait();
            }
        }

        return switch(atomicRef.get()) {
            case FutureResult.Success<T>(T value)-> value;
            case FutureResult.Failure<T>(Throwable error) ->
                throw new CompletionException(error);
        };
    }
    
    @Override
    public boolean isCompleted() {
        return atomicRef.get() != null;
    }
    
    @Override
    public Optional<FutureResult<T>> value() {
        return Optional.ofNullable(atomicRef.get());
    }
    
    @Override
    public MyFuture<T> toFuture() {
        // https://github.com/scala/scala/blob/v2.13.16/src/library/scala/concurrent/impl/Promise.scala
        // возвращаем сами себя как тип MyFuture
        return this;
    }
    
    @Override
    public void onComplete(Consumer<FutureResult<T>> callback, Executor executor) {
        Objects.requireNonNull(callback);
        Objects.requireNonNull(executor);
        
        // регистрируем действие, которое выполним после получения результата
        Consumer<FutureResult<T>> scheduledCallback = result -> dispatch(callback, result, executor);
        
        // Допустим, мы сделали следующее:
        // 1) сделали Promise, получили из него Future
        // 2) выполнили Promise
        // 3) регистрируем через map новый Future на вычисленный.
        // Раз Future выполняется лишь единожды,
        // то простое добавление коллбэка равно тому, что мы добавляем на уже готовый фьюч,
        // а потому это физически невыполнимый коллбэк. Потому, если фьюч уже готов,
        // нужно сразу отдать пулу потоков этот коллбэк на исполнение
        FutureResult<T> result;
        synchronized (this) {
            result = atomicRef.get();
            if (result == null) {
                callbacks.add(scheduledCallback);
                return;
            }
        }
        
        // Если Future всё-таки не null,
        // то регистрируем callback
        scheduledCallback.accept(result);
    }
    
    @Override
    public void completeWith(MyFuture<T> other, Executor executor) {
        other.onComplete(this::tryComplete, task -> execute(executor, task, this::tryFailure));
    }
    
    /**
     * Создаём исполняемый run для нашего потока, закидываем его в пул
     */
    private void dispatch(Consumer<FutureResult<T>> callback, FutureResult<T> result, Executor executor) {
        execute(executor, () -> {
            try {
                callback.accept(result);
            } catch (Throwable e) {
                e.printStackTrace();
            }
        }, Throwable::printStackTrace);
    }
    
    /**
     * Создание любого Future должно создавать связанный с ним Promise,
     * получать из него Future и отдавать на вычисление в пул потоков
     */
    public static <T> MyFuture<T> of(Callable<T> f, Executor executor) {
        Objects.requireNonNull(f);
        Objects.requireNonNull(executor);
        MyDefaultPromise<T> promise = new MyDefaultPromise<>();
        
        execute(executor, () -> {
            try {
                promise.trySuccess(f.call());
            } catch (Throwable e) {
                promise.tryFailure(e);
            }
        }, promise::tryFailure);
        
        return promise.toFuture();
    }
    
    /**
     * Любой map на Future не может вычислить результат и не должен
     * вызывать выполнение фьюча при своём вызове. Потому, идём на хитрость и плодим
     * новый фьюч (т.е. ещё и промиз, см. описание метода of), который регистрируется на
     * этот фьюч и ждёт пока он завершится. А зарегистрировавшему возвращается
     * Future для наблюдений за состоянием.
     */
    @Override
    public <R> MyFuture<R> map(Function<T, R> f, Executor executor) {
        Objects.requireNonNull(f);
        return transformSuccess(
            (value, promise) -> promise.trySuccess(f.apply(value)),
            executor
        );
    }
    

    @Override
    public <R> MyFuture<R> flatMap(Function<T, MyFuture<R>> f, Executor executor) {
        Objects.requireNonNull(f);
        return transformSuccess(
            (value, promise) -> promise.completeWith(f.apply(value), executor),
            executor
        );
    }
    
    /**
     * Общий метод для map и flatMap.
     * Общая логика: на текущий Future регистрируется новый Promise, который заполняется
     * при заполнении текущего асинхронного события (метод this.tryComplete),
     * а затем вызывает уже свою переданную функцию для своего события.
     * Если текущий Future - Failure, то новый Future заполнится им.
     * Если Success, то применится action
     *
     * @param action действие, выполняемое при успехе текущего асинхронного события
     * @param executor пул потоков, на котором всё запустится
     * @return Future для наблюдений за зарегистрированным асинхронным событием
     */
    private <R> MyFuture<R> transformSuccess(BiConsumer<T, MyPromise<R>> action, Executor executor) {
        
        MyPromise<R> promise = new MyDefaultPromise<>();
        
        this.onComplete(result -> {
            try {
                switch (result) {
                    case FutureResult.Success<T>(var value) ->
                        action.accept(value, promise);
                    
                    case FutureResult.Failure<T>(var error) ->
                        promise.tryFailure(error);
                }
            } catch (Throwable e) {
                promise.tryFailure(e);
            }

        }, task -> execute(executor, task, promise::tryFailure));
        
        return promise.toFuture();
    }
    
    /**
     * Если пул потоков откажется принять нашу задачу,
     * она может просто зависнуть, поэтому мы сразу это отловим и вернём Failure
     */
    private static void execute(Executor executor, Runnable task, Consumer<RejectedExecutionException> onRejected) {
        try {
            executor.execute(task);
        } catch (RejectedExecutionException e) {
            onRejected.accept(e);
        }
    }
}
