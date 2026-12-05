- **The agent schedules blocking queues, parks and `StampedLock`s, and says what blocks for
  real.** A blocking queue's `put` and `take`, `LockSupport.park` and a `StampedLock`'s
  `writeLock` and `readLock` got a point but blocked for real, so correct code using them ended
  `stuck` after ten seconds instead of passing. They're now scheduled: what blocks but can be
  tried is tried, and tried again each time another thread has moved, and a park waits for its
  unpark, so correct code passes and a wait no thread will end is a deadlock, `waits for room in
  ArrayBlockingQueue #1`, `parks, and no thread will unpark it`. A read lock of a
  `ReentrantReadWriteLock` is held by many threads at once, and a lock taken by `tryLock` makes
  another wait for it. What still blocks for real, a `CountDownLatch` or a `SynchronousQueue`,
  is named when the run fails: `thread 1 is blocked in CountDownLatch.await, which proptastic
  doesn't schedule`, as proptastic's limit, not a deadlock in the code (decision 65).
