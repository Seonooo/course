package com.example.course.support;

import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntConsumer;

public final class ConcurrencyTestSupport {

  private ConcurrencyTestSupport() {}

  /**
   * N개 스레드를 출발선에 정렬해 동시에 task를 실행하고, 모두 완료될 때까지 대기한다.
   *
   * <p>설계: CyclicBarrier로 출발 동기화 + 첫 스레드 예외를 호출자에게 AssertionError로 노출 (silent fail 방지) + 60초 타임아웃으로
   * 무한 대기 회피.
   */
  public static void runConcurrently(int threadCount, IntConsumer task)
      throws InterruptedException {
    // Pool size = threadCount: 동시성 테스트는 모든 스레드가 동시에 진행되어야 race 재현 가능.
    // 32 등으로 cap하면 큐잉되어 CyclicBarrier가 도달 대기 중 BrokenBarrierException 발생.
    ExecutorService executor = Executors.newFixedThreadPool(threadCount);
    CyclicBarrier startBarrier = new CyclicBarrier(threadCount);
    AtomicReference<Throwable> firstError = new AtomicReference<>();

    for (int i = 0; i < threadCount; i++) {
      final int idx = i;
      executor.submit(
          () -> {
            try {
              startBarrier.await(10, TimeUnit.SECONDS);
              task.accept(idx);
            } catch (InterruptedException e) {
              Thread.currentThread().interrupt();
              firstError.compareAndSet(null, e);
            } catch (BrokenBarrierException | TimeoutException e) {
              firstError.compareAndSet(null, e);
            } catch (Throwable t) {
              firstError.compareAndSet(null, t);
            }
          });
    }
    executor.shutdown();
    boolean finished = executor.awaitTermination(60, TimeUnit.SECONDS);
    if (!finished) {
      executor.shutdownNow();
      throw new AssertionError("동시 실행이 60초 내에 완료되지 않음");
    }
    Throwable err = firstError.get();
    if (err != null) {
      throw new AssertionError("스레드 내 예외 발생: " + err, err);
    }
  }
}
