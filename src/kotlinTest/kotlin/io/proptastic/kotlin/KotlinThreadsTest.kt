package io.proptastic.kotlin

import io.proptastic.Proptastic.forAll
import io.proptastic.Proptastic.lock
import io.proptastic.Proptastic.longs
import io.proptastic.Proptastic.record
import io.proptastic.Proptastic.step
import io.proptastic.Proptastic.steps
import io.proptastic.Proptastic.thread
import io.proptastic.core.PropertyFailure
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/** A Kotlin account: `withdraw` holds its lock throughout; `withdrawInTwo` lets it go between. */
class KotlinAccount(
    private var balance: Long,
    private val lock: ReentrantLock,
) {
    fun withdraw(amount: Long): Boolean =
        lock.withLock {
            if (balance < amount) return false
            balance -= amount
            true
        }

    fun withdrawInTwo(amount: Long): Boolean {
        val enough = lock.withLock { balance >= amount }
        if (!enough) return false
        lock.withLock { balance -= amount }
        return true
    }
}

/** Steps on threads from Kotlin: `record`, `lock`, `thread` and `.threads` as Kotlin calls them. */
class KotlinThreadsTest {
    private fun amounts() = longs().atLeast(1).atMost(100)

    @Test
    fun anAccountThatHoldsItsLockPasses() {
        forAll(
            steps { KotlinAccount(100, lock("account")) }
                .step("withdraw", amounts()) { account, amount -> record(account.withdraw(amount)) },
        ).threads(2).seed(1).tries(20).check()
    }

    @Test
    fun checkThenActIsFound() {
        val failure =
            assertThrows<PropertyFailure> {
                forAll(
                    steps { KotlinAccount(100, lock("account")) }
                        .step("withdraw", amounts()) { account, amount ->
                            record(account.withdrawInTwo(amount))
                        },
                ).threads(2)
                    .example(thread(step("withdraw", 60L)), thread(step("withdraw", 60L)))
                    .tries(0)
                    .check()
            }
        assertThat(failure.message)
            .startsWith("no order of the threads' steps, one at a time, gives what they saw")
            .contains("they saw:       thread 1: withdraw(60) → true")
    }
}
