/*
 * This file is part of Burningwave Core.
 *
 * Author: Roberto Gentili
 *
 * Hosted at: https://github.com/burningwave/core
 *
 * --
 *
 * The MIT License (MIT)
 *
 * Copyright (c) 2019 Roberto Gentili
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated
 * documentation files (the "Software"), to deal in the Software without restriction, including without
 * limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of
 * the Software, and to permit persons to whom the Software is furnished to do so, subject to the following
 * conditions:
 *
 * The above copyright notice and this permission notice shall be included in all copies or substantial
 * portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT
 * LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO
 * EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN
 * AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE
 * OR OTHER DEALINGS IN THE SOFTWARE.
 */
package org.burningwave.core.classes;

import static org.burningwave.core.assembler.StaticComponentContainer.ManagedLoggerRepository;
import static org.burningwave.core.assembler.StaticComponentContainer.Paths;
import static org.burningwave.core.assembler.StaticComponentContainer.Streams;

import java.io.File;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.burningwave.core.io.FileSystemItem;

/**
 * The generator of a compilation unit: the package declaration, the imports and the classes. The public types used by
 * the classes are imported automatically, unless their type declaration uses the fully qualified name. See
 * {@link ClassFactory} for an example.
 */
public class UnitSourceGenerator extends SourceGenerator.Abst {

	private static final long serialVersionUID = -954913599817628229L;

	private String packageName;
	private Collection<String> imports;
	private Collection<ClassSourceGenerator> classes;

	private UnitSourceGenerator(String packageName) {
		this.packageName = packageName;
	}

	/**
	 * Creates the generator of a compilation unit of a package.
	 *
	 * @param packageName the name of the package
	 * @return the new generator
	 */
	public static UnitSourceGenerator create(String packageName) {
		return new UnitSourceGenerator(packageName);
	}

	/**
	 * Adds imports.
	 *
	 * @param imports the names of the imported types or packages, such as {@code java.util.*}
	 * @return this generator
	 */
	public UnitSourceGenerator addImport(String... imports) {
		Optional.ofNullable(this.imports).orElseGet(() -> this.imports = new ArrayList<>());
		for (String imprt : imports) {
			this.imports.add(normalize(imprt));
		}
		return this;
	}

	/**
	 * Adds static imports of members of a class.
	 *
	 * @param cls the class
	 * @param innerElements the names of the members, or {@code *}
	 * @return this generator
	 */
	public UnitSourceGenerator addStaticImport(java.lang.Class<?> cls, String... innerElements) {
		for (String innerElement : innerElements) {
			addStaticImport(normalize(cls.getName()) + "." + innerElement);
		}
		return this;
	}

	/**
	 * Adds static imports.
	 *
	 * @param imports the fully qualified names of the imported members
	 * @return this generator
	 */
	public UnitSourceGenerator addStaticImport(String... imports) {
		Optional.ofNullable(this.imports).orElseGet(() -> this.imports = new ArrayList<>());
		for (String imprt : imports) {
			this.imports.add("static " + normalize(imprt));
		}
		return this;
	}

	/**
	 * Adds imports of classes: the classes that are not public are not imported and a warning is logged.
	 *
	 * @param classes the classes
	 * @return this generator
	 */
	public UnitSourceGenerator addImport(java.lang.Class<?>... classes) {
		for (java.lang.Class<?> cls : classes) {
			if (Modifier.isPublic(cls.getModifiers())) {
				this.addImport(normalize(cls.getName()));
			} else {
				ManagedLoggerRepository.logWarn(getClass()::getName, "Could not import {} because its modifier is not public", cls.getName());
			}
		}
		return this;
	}

	/**
	 * Adds classes to the compilation unit.
	 *
	 * @param clazzes the generators of the classes
	 * @return this generator
	 */
	public UnitSourceGenerator addClass(ClassSourceGenerator... clazzes) {
		Optional.ofNullable(this.classes).orElseGet(() -> this.classes = new ArrayList<>());
		for (ClassSourceGenerator cls : clazzes) {
			classes.add(cls);
		}
		return this;
	}

	private Set<String> getImports() {
		List<String> imports = new ArrayList<>();
		Optional.ofNullable(this.imports).ifPresent(imprts -> {
			imprts.forEach(imprt -> {
				imports.add("import " + normalize(imprt.replace("$", ".")) + ";");
			});
		});

		getTypeDeclarations().forEach(typeDeclaration -> {
			Boolean isPublic = typeDeclaration.isPublic();
			String className = typeDeclaration.getName();
			if (isPublic == null || isPublic) {
				boolean useFullyQualifiedName = typeDeclaration.useFullyQualifiedName();
				if (!useFullyQualifiedName) {
					Optional.ofNullable(className).ifPresent(clsName -> {
						imports.add("import " + normalize(clsName.replace("$", ".")) + ";");
					});
				}
			} else {
				ManagedLoggerRepository.logWarn(getClass()::getName, "Could not import {} because its modifier is not public", className);
			}
		});
		Collections.sort(imports);
		return new LinkedHashSet<>(imports);
	}

	Collection<TypeDeclarationSourceGenerator> getTypeDeclarations() {
		Collection<TypeDeclarationSourceGenerator> types = new ArrayList<>();
		Optional.ofNullable(classes).ifPresent(clazzes -> {
			clazzes.forEach(cls -> {
				types.addAll(cls.getTypeDeclarations());
			});
		});
		return types;
	}

	Map<String, ClassSourceGenerator> getAllClasses() {
		Map<String, ClassSourceGenerator> allClasses = new HashMap<>();
		Optional.ofNullable(classes).ifPresent(classes -> {
			classes.forEach(cls -> {
				allClasses.put(packageName + "." + cls.getTypeDeclaration().getSimpleName(), cls);
				cls.getAllInnerClasses().entrySet().forEach(innerClass -> {
					allClasses.put(packageName + "." + innerClass.getKey(), innerClass.getValue());
				});
			});
		});
		return allClasses;
	}

	UnitSourceGenerator setPackageName(String packageName) {
		this.packageName = packageName;
		return this;
	}

	String getPackageName() {
		return this.packageName;
	}

	ClassSourceGenerator getClass(String className) {
		return getAllClasses().get(className);
	}

	private String normalize(String imprt) {
		if (imprt.contains("[")) {
			imprt = imprt.replace("[L", "").replace("[", "").replace("]", "").replace(";", "");
		}
		return imprt;
	}

	/**
	 * Returns the source code of the compilation unit, with the imports sorted.
	 *
	 * @return the source code
	 */
	@Override
	public String make() {
		return getOrEmpty(
			Arrays.asList("package " + packageName + ";", "\n", getImports(), "\n", getOrEmpty(classes, "\n\n")), "\n"
		);
	}

	/**
	 * Writes the source code into a file under a folder, in the folder of the package, replacing the existing file: see
	 * {@link #storeToClassPath(String, boolean)}.
	 *
	 * @param classPathFolder the absolute path of the base folder
	 * @return the file written
	 */
	public FileSystemItem storeToClassPath(String classPathFolder) {
		return storeToClassPath(classPathFolder, true);
	}

	/**
	 * Writes the source code into a file under a folder, in the folder of the package. The file takes the name of the
	 * public class, or of the first class, with the {@code .java} extension.
	 *
	 * @param classPathFolder the absolute path of the base folder
	 * @param overwriteExisting if {@code false}, an existing file is not replaced
	 * @return the file written, or {@code null} if the file exists and it has not been replaced
	 */
	public FileSystemItem storeToClassPath(String classPathFolder, boolean overwriteExisting) {
		classPathFolder = Paths.clean(classPathFolder);
		String unitRelativePath = packageName != null? packageName.replace(".", "/") : "";
		String fileName = null;
		for (ClassSourceGenerator cSG : classes) {
			if (fileName == null || (cSG.getModifier() != null && Modifier.isPublic(cSG.getModifier()))) {
				fileName = cSG.getSimpleName() + ".java";
				if (cSG.getModifier() != null && Modifier.isPublic(cSG.getModifier())) {
					break;
				}
			}
		}
		if (fileName != null) {
			unitRelativePath += "/" + fileName;
		} else {
			unitRelativePath += "/" + UUID.randomUUID().toString() + ".java";
		}
		if (!overwriteExisting && new File(classPathFolder + "/" + unitRelativePath).exists()) {
			ManagedLoggerRepository.logWarn(getClass()::getName, "Could not write {} because already exists", classPathFolder + "/" + unitRelativePath);
			return null;
		}
		return Streams.store(classPathFolder + "/" + unitRelativePath, make().getBytes());
	}
}
