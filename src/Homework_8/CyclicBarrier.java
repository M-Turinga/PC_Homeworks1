package Homework_8;

import java.util.concurrent.CountDownLatch;

//Запуск: java CyclicBarrier.java
public class CyclicBarrier {
    private final int parties;
    private final Runnable barrierAction;
    private int count;
    private Generation generation = new Generation();

    private static class Generation {
        boolean broken;
    }

    public CyclicBarrier(int parties, Runnable barrierAction) {
        if (parties <= 0) {
            throw new IllegalArgumentException("Число потоков должно быть положительным");
        }
        this.parties = parties;
        this.count = parties;
        this.barrierAction = barrierAction;
    }

    public CyclicBarrier(int parties) {
        this(parties, null);
    }

    public synchronized void await() throws InterruptedException {
        Generation currentGeneration = generation;

        if (currentGeneration.broken) {
            throw new IllegalStateException("Барьер сломан");
        }

        // Если поток уже был прерван, остальные не должны ждать его бесконечно
        if (Thread.interrupted()) {
            breakBarrier();
            throw new InterruptedException();
        }

        count--;
        if (count == 0) {
            try {
                if (barrierAction != null) {
                    barrierAction.run();
                }
                nextGeneration();
                return;
            } catch (RuntimeException | Error exception) {
                breakBarrier();
                throw exception;
            }
        }

        while (true) {
            try {
                wait();
            } catch (InterruptedException exception) {
                if (currentGeneration == generation && !currentGeneration.broken) {
                    breakBarrier();
                    throw exception;
                }

                Thread.currentThread().interrupt();
            }

            if (currentGeneration.broken) {
                throw new IllegalStateException("Барьер сломан");
            }
            if (currentGeneration != generation) {
                return;
            }
        }
    }

    private void nextGeneration() {
        count = parties;
        generation = new Generation();
        notifyAll();
    }

    private void breakBarrier() {
        generation.broken = true;
        count = parties;
        notifyAll();
    }

    public static void main(String[] args) throws InterruptedException {
        int threadCount = 3;
        CyclicBarrier barrier = new CyclicBarrier(threadCount,
                new Runnable() {
                    @Override
                    public void run() {
                        System.out.println("Все потоки дошли до барьера");
                    }
                });
        CountDownLatch done = new CountDownLatch(threadCount);

        for (int i = 1; i <= threadCount; i++) {
            int id = i;
            new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        System.out.println("Поток " + id + " выполняет этап 1");
                        Thread.sleep(id * 500L);
                        barrier.await();

                        System.out.println("Поток " + id + " выполняет этап 2");
                        Thread.sleep(id * 500L);
                        barrier.await();

                        System.out.println("Поток " + id + " завершил работу");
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
}
