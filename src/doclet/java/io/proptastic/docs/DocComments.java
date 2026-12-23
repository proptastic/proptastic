package io.proptastic.docs;

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.ModifiersTree;
import com.sun.source.tree.PackageTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.DocTrees;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreePathScanner;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.lang.model.element.Modifier;
import javax.tools.ToolProvider;

/// Every declaration the Javadoc shows has a doc comment (the contract's D6): each type, method,
/// constructor, annotation element, field and enum constant that's public or protected, in a type
/// that is too. `@Internal` ones too, as the javadoc jar shows them; not a method that says
/// `@Override`, whose doc is the method it overrides.
///
/// Checkstyle held this as `MissingJavadocType`, `MissingJavadocMethod` and `JavadocVariable`, but
/// Checkstyle reads only `/** … */`, and the API's comments are Markdown, `///` (decision 186). So
/// this reads the sources as javac does, which knows both, and asks the same of either.
///
/// And none of them cites the contract by number, `(decision 120)` or `(E27)`: a reader of the
/// Javadoc can't look one up. It says what was decided instead, and the number belongs in a comment
/// on the code. Each package has a description too, held to the same.
///
/// Run as `DocComments <directory>...`: every `.java` file under each, parsed and never compiled,
/// so it needs no class path. It fails naming each declaration with none, or that cites one.
public final class DocComments {
  /// A decision, or an edition's difference, by its number, wherever a line breaks.
  private static final Pattern CITED =
      Pattern.compile("\\bdecisions?\\s+\\d+|\\([EJRS]\\d{1,2}[,)]|, [EJRS]\\d{1,2}\\)");

  private DocComments() {}

  public static void main(String[] args) throws IOException {
    var missing = new ArrayList<String>();
    for (Path file : sources(args)) {
      missing.addAll(missing(file));
    }
    if (!missing.isEmpty()) {
      throw new IllegalStateException(
          "every public declaration has a doc comment (the contract's D6) that cites no decision by"
              + " its number, and these don't:\n  "
              + String.join("\n  ", missing));
    }
  }

  private static List<Path> sources(String... directories) throws IOException {
    var files = new ArrayList<Path>();
    for (String directory : directories) {
      try (Stream<Path> walk = Files.walk(Path.of(directory))) {
        walk.filter(path -> path.toString().endsWith(".java")).sorted().forEach(files::add);
      }
    }
    return files;
  }

  /// Each declaration in `file` the Javadoc shows whose doc comment is missing or cites the
  /// contract, as `file:line name`, and what's wrong.
  static List<String> missing(Path file) {
    var javac = ToolProvider.getSystemJavaCompiler();
    var files = javac.getStandardFileManager(null, Locale.ROOT, null);
    var task =
        (JavacTask)
            javac.getTask(
                null, files, null, List.of("-proc:none"), null, files.getJavaFileObjects(file));
    var trees = DocTrees.instance(task);
    var found = new ArrayList<String>();
    try {
      for (CompilationUnitTree unit : task.parse()) {
        new Shown(trees, unit, found).scan(unit, null);
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return found;
  }

  /// How far a declaration is seen, least first, as Checkstyle's scopes are.
  enum Scope {
    PRIVATE,
    PACKAGE,
    PROTECTED,
    PUBLIC;

    boolean shown() {
      return compareTo(PROTECTED) >= 0;
    }

    static Scope of(ModifiersTree modifiers) {
      var flags = modifiers.getFlags();
      if (flags.contains(Modifier.PUBLIC)) {
        return PUBLIC;
      }
      if (flags.contains(Modifier.PROTECTED)) {
        return PROTECTED;
      }
      return flags.contains(Modifier.PRIVATE) ? PRIVATE : PACKAGE;
    }
  }

  /// Walks one file's declarations, noting each the Javadoc shows that has no doc comment.
  private static final class Shown extends TreePathScanner<Void, Void> {
    private final DocTrees trees;
    private final CompilationUnitTree unit;
    private final List<String> found;

    Shown(DocTrees trees, CompilationUnitTree unit, List<String> found) {
      this.trees = trees;
      this.unit = unit;
      this.found = found;
    }

    @Override
    public Void visitPackage(PackageTree named, Void unused) {
      if (unit.getSourceFile().getName().endsWith("package-info.java")) {
        need(named.getPackageName().toString(), true);
      }
      return null;
    }

    @Override
    public Void visitClass(ClassTree type, Void unused) {
      if (inTypeBody() && shownWithin(getCurrentPath().getParentPath())) {
        need(type.getSimpleName(), scope(type.getModifiers()).shown());
      }
      return super.visitClass(type, null);
    }

    @Override
    public Void visitMethod(MethodTree method, Void unused) {
      if (inTypeBody() && shownWithin(getCurrentPath().getParentPath()) && !overrides(method)) {
        var name = method.getName().contentEquals("<init>") ? enclosing() : method.getName();
        need(name, scope(method.getModifiers()).shown() && !enumConstructor());
      }
      return null; // a local or anonymous class in its body is no part of the API
    }

    @Override
    public Void visitVariable(VariableTree field, Void unused) {
      if (inTypeBody() && shownWithin(getCurrentPath().getParentPath())) {
        need(field.getName(), scope(field.getModifiers()).shown());
      }
      return null;
    }

    /// Whether what the path is at is a member of a type, not a local or anonymous class's.
    private boolean inTypeBody() {
      var parent = getCurrentPath().getParentPath();
      return parent == null
          || parent.getLeaf() instanceof CompilationUnitTree
          || (parent.getLeaf() instanceof ClassTree && named(parent));
    }

    /// Whether every type around `path`'s leaf, from it outward, is shown.
    private boolean shownWithin(TreePath path) {
      for (var at = path; at != null; at = at.getParentPath()) {
        if (at.getLeaf() instanceof ClassTree type && !scopeAt(at, type).shown()) {
          return false;
        }
      }
      return true;
    }

    private static boolean named(TreePath path) {
      return !((ClassTree) path.getLeaf()).getSimpleName().isEmpty();
    }

    /// The scope of what the path is at: a member of an interface or annotation is public unless it
    /// says private, an enum constant always.
    private Scope scope(ModifiersTree modifiers) {
      return scopeIn(getCurrentPath().getParentPath(), modifiers);
    }

    private static Scope scopeAt(TreePath path, ClassTree type) {
      return scopeIn(path.getParentPath(), type.getModifiers());
    }

    private static Scope scopeIn(TreePath parent, ModifiersTree modifiers) {
      var own = Scope.of(modifiers);
      if (parent != null
          && parent.getLeaf() instanceof ClassTree outer
          && isInterface(outer)
          && own != Scope.PRIVATE) {
        return Scope.PUBLIC;
      }
      return own;
    }

    private static boolean isInterface(ClassTree type) {
      return type.getKind() == Tree.Kind.INTERFACE || type.getKind() == Tree.Kind.ANNOTATION_TYPE;
    }

    private boolean enumConstructor() {
      var outer = getCurrentPath().getParentPath().getLeaf();
      return outer.getKind() == Tree.Kind.ENUM
          && ((MethodTree) getCurrentPath().getLeaf()).getName().contentEquals("<init>");
    }

    private static boolean overrides(MethodTree method) {
      return method.getModifiers().getAnnotations().stream()
          .map(annotation -> annotation.getAnnotationType().toString())
          .anyMatch(name -> name.equals("Override") || name.equals("java.lang.Override"));
    }

    private CharSequence enclosing() {
      return ((ClassTree) getCurrentPath().getParentPath().getLeaf()).getSimpleName();
    }

    private void need(CharSequence name, boolean shown) {
      if (!shown) {
        return;
      }
      var comment = trees.getDocComment(getCurrentPath());
      var cited = CITED.matcher(comment == null ? "" : comment);
      boolean cites = cited.find();
      if (comment == null || cites) {
        var at = trees.getSourcePositions().getStartPosition(unit, getCurrentPath().getLeaf());
        var line = unit.getLineMap().getLineNumber(at);
        found.add(
            unit.getSourceFile().getName()
                + ":"
                + line
                + " "
                + name
                + (cites ? " cites " + cited.group() : " has none"));
      }
    }
  }
}
