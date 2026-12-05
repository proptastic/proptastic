package io.proptastic;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Generates typed steps for a stateful test from an interface of them: each abstract method is a
 * step, named by the method, its arguments typed by its parameters. For {@code @StepBuilder
 * interface Banking}, proptastic's annotation processor writes two classes beside it:
 *
 * <ul>
 *   <li>{@code BankingSteps}, the steps: {@code BankingSteps.steps(Accounts::new).deposit(people(),
 *       amounts())}, a {@link Steps} whose every step calls that method on a state that implements
 *       {@code Banking}, then {@code .when} and {@code .invariant} as on any steps;
 *   <li>{@code BankingStep}, one step, for a pin: {@code .example(deposit("alice", 1L), …)} with
 *       {@code import static bank.BankingStep.*}, as a failure's {@code pin it:} line writes it.
 * </ul>
 *
 * <p>A value a step makes that later steps use is a {@link Handle}: {@code @Handle("account") long
 * open()} keeps what it returns, {@code deposit(@Handle("account") long account, long amount)}
 * draws one, and {@code BankingStep.account(1)} names the first in a pin, {@code .example(open(),
 * deposit(account(1), 1L))}.
 *
 * <p>A renamed step, or one whose arguments change, then breaks the test and its pins when they're
 * compiled, not when they run. The processor runs when proptastic is on the annotation processor
 * path: Gradle's {@code testAnnotationProcessor}, or Maven's {@code annotationProcessorPaths}.
 */
@Documented
@Retention(RetentionPolicy.SOURCE)
@Target(ElementType.TYPE)
public @interface StepBuilder {}
