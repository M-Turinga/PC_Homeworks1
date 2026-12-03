package Homework_7;

import java.time.LocalTime;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;

/**
 * Семафор с ожиданием потоков через парковку.
 * Разрешения хранятся в атомарном счётчике. Если разрешений недостаточно,
 * поток регистрируется в очереди и засыпает через LockSupport.park().
 * После release() ожидающие потоки получают сигнал через unpark().
 */
//Запуск:  java MySemaphore.java
public class MySemaphore {
    private final AtomicInteger permits;
    private final ConcurrentLinkedQueue<Thread> waiters =
            new ConcurrentLinkedQueue<>();

    public MySemaphore(int initialPermits) {
        if (initialPermits < 0) {
            throw new IllegalArgumentException("Число разрешений не может быть отрицательным");
        }
        permits = new AtomicInteger(initialPermits);
    }

    public void acquire(int n) {
        checkAmount(n);

        while (true) {
            int available = permits.get();
            if (available >= n && permits.compareAndSet(available, available - n)) {
                return;
            }

            Thread current = Thread.currentThread();
            waiters.add(current);
            try {
                // Повторная проверка нужна, чтобы не потеряться между первой проверкой и park()
                available = permits.get();
                if (available >= n && permits.compareAndSet(available, available - n)) {
                    return;
                }
                LockSupport.park(this);
            } finally {
                waiters.remove(current);
            }
        }
    }

    public void release(int n) {
        checkAmount(n);

        while (true) {
            int available = permits.get();
            if (available > Integer.MAX_VALUE - n) {
                throw new IllegalStateException("Переполнение числа разрешений");
            }
            if (permits.compareAndSet(available, available + n)) {
                break;
            }
        }

        // Будим всех
        for (Thread waiter : waiters) {
            LockSupport.unpark(waiter);
        }
    }

    private static void checkAmount(int n) {
        if (n <= 0) {
            throw new IllegalArgumentException(
                    "Количество разрешений должно быть положительным");
        }
    }

    public static void main(String[] args) throws InterruptedException {
        MySemaphore semaphore = new MySemaphore(2);
        int threadCount = 5;
        CountDownLatch done = new CountDownLatch(threadCount);

        for (int i = 1; i <= threadCount; i++) {
            int id = i;
            new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        System.out.println("Поток " + id + " ждёт разрешение");
                        semaphore.acquire(1);
                        try {
                            System.out.println("Поток " + id + " вошёл [" + now() + "]");
                            Thread.sleep(1000);
                            System.out.println("Поток " + id + " вышел  [" + now() + "]");
                        } finally {
                            semaphore.release(1);
                        }
                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                    } finally {
                        done.countDown();
                    }
                }
            }, "Поток-" + id).start();
        }

        done.await();
        System.out.println("Все потоки завершились");
    }

    private static String now() {
        return LocalTime.now().toString().substring(0, 12);
    }
}
