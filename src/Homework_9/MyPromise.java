package Homework_9;


import java.util.concurrent.Executor;

/**
 * <p>
 *     Promise - контейнер для будущих вычислений асинхронной операции.
 *     Удобно рассматривать Promise и Future как парный read/write этой самой операции.
 *     Если Future предоставляет возможность прочитать результат асинхронных вычислений, то
 *     через Promise производится запись.
 * </p>
 * <p>
 *     Важно, что ни один из них ничего не вычисляет.
 *     Нашей главной проблемой было именно представление результата, который появится
 *     в будущем. Чтобы "подставить" его заранее - есть Future,
 *     чтобы выдать его "из будущего" или проще - записать результат, был создан Promise.
 * </p>
 */
public interface MyPromise<T> {
    
    /**
     * Отдаёт Future, через который можно читать результат текущего Promise
     * когда мы его выставим
     * @return представление результата Promise, т.е. Future
     */
    MyFuture<T> toFuture();
    
    /**
     * Проверка, был ли Promise уже выполнен
     */
    boolean isCompleted();
    
    /**
     * Возможность записать результат асинхронных вычислений.
     * Когда результат записывается, вызываются все внутренние коллбэки во фьючах.
     * @param result конкретный полученный результат для вычисления Promise
     * @return удалось ли установить результат
     */
    boolean tryComplete(FutureResult<T> result);
    
    /**
     * Обёртка над tryComplete - предполагает
     * выставление успешного вычисления в связанный фьюч
     * @param value результат успешных вычислений
     * @return удалось ли установить результат
     */
    default boolean trySuccess(T value) {
        return tryComplete(new FutureResult.Success<>(value));
    }
    
    /**
     * Обёртка над tryComplete - предполагает
     * выставление ошибки вычисления в связанный фьюч
     * @param error представление ошибки вычислений
     * @return удалось ли установить результат
     */
    default boolean tryFailure(Throwable error) {
        return tryComplete(new FutureResult.Failure<>(error));
    }
    
    /**
     * Метод, через который можно реализовать flatMap.
     * Т.е. передачу потенциального незавершённого Future для
     * навешивания на него текущего Promise с новым Future
     */
    void completeWith(MyFuture<T> other, Executor executor);
}
