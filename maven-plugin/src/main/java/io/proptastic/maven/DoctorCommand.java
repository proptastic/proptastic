package io.proptastic.maven;

import io.proptastic.commands.Doctor;
import io.proptastic.commands.Run;
import java.time.Clock;
import java.time.ZoneId;
import java.util.List;

/**
 * {@code proptastic:doctor}: what's wrong with how the module uses proptastic, as {@code proptastic
 * doctor} says it (decision 228). It reads files: no phase comes before it, so nothing is compiled
 * and no test runs.
 */
final class DoctorCommand extends Command {
  private final Doctor doctor;

  DoctorCommand(Build build) {
    super(build);
    var setup =
        new Doctor.Setup(
            System.getenv(),
            build.settings(),
            "the plugin's <configuration>",
            Surefire.names(build.project()));
    doctor =
        new Doctor(
            build.said(build.options("doctor")),
            setup,
            build.root(),
            Clock.system(ZoneId.systemDefault()));
  }

  @Override
  Run.Answer answer() {
    return doctor.answer(List.of(build.module()), build.root());
  }
}
