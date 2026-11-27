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

import static org.burningwave.core.assembler.StaticComponentContainer.Classes;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Optional;

/**
 * The generator of the declaration of a type, as it appears in the declaration of a class or of a variable, or as a
 * return type: its name, with its generics, such as {@code Map<String, Integer>}, and its array or varargs markers. By
 * default the simple name is used and the {@link UnitSourceGenerator} imports the type.
 */
public class TypeDeclarationSourceGenerator extends SourceGenerator.Abst {

	private static final long serialVersionUID = -7814557670243517814L;

	private boolean isVarArgs;
	private boolean useFullyQualifiedName;
	private Boolean publicFlag;
	private String name;
	private String simpleName;
	private Collection<GenericSourceGenerator> generics;
	private BodySourceGenerator parameters;

	private TypeDeclarationSourceGenerator(String name, String simpleName) {
		this.name = name;
		this.simpleName = simpleName;
	}

	private TypeDeclarationSourceGenerator(Class<?> clazz) {
		if (!clazz.isPrimitive() && !(clazz.isArray() && Classes.getComponentType(clazz).isPrimitive())) {
			this.name = clazz.getName();
		}
		publicFlag = Modifier.isPublic(clazz.getModifiers());
		this.simpleName = clazz.getSimpleName();
	}

	private TypeDeclarationSourceGenerator() {}

	/**
	 * Creates the declaration of a type.
	 *
	 * @param name the fully qualified name of the type, used for the import
	 * @param simpleName the simple name of the type
	 * @return the new generator
	 */
	public static TypeDeclarationSourceGenerator create(String name, String simpleName) {
		return new TypeDeclarationSourceGenerator(name, simpleName);
	}

	/**
	 * Creates the declaration of a type that is not imported, such as a class being generated.
	 *
	 * @param simpleName the simple name of the type
	 * @return the new generator
	 */
	public static TypeDeclarationSourceGenerator create(String simpleName) {
		return new TypeDeclarationSourceGenerator(null, simpleName);
	}

	/**
	 * Creates the declaration of a class: it is imported if it is public and it is not primitive.
	 *
	 * @param cls the class
	 * @return the new generator
	 */
	public static TypeDeclarationSourceGenerator create(java.lang.Class<?> cls) {
		return new TypeDeclarationSourceGenerator(cls);
	}

	/**
	 * Creates a declaration made only of generics, such as {@code <T>} before the return type of a generic method.
	 *
	 * @param generics the generics
	 * @return the new generator
	 */
	public static TypeDeclarationSourceGenerator create(GenericSourceGenerator... generics) {
		return new TypeDeclarationSourceGenerator().addGeneric(generics);
	}

	/**
	 * Sets whether the type is followed by a list of arguments in parentheses, as in a constructor call or in an enum
	 * constant.
	 *
	 * @param flag {@code true} to add the list of arguments
	 * @return this generator
	 */
	public TypeDeclarationSourceGenerator setAsParameterizable(boolean flag) {
		if (flag) {
			if (parameters == null) {
				parameters = BodySourceGenerator.create().setDelimiters("(\n", "\n)").setElementPrefix("\t").setBodyElementSeparator(", ");
			}
		} else {
			parameters = null;
		}
		return this;
	}

	/**
	 * Sets whether the type is followed by the varargs marker, {@code ...}.
	 *
	 * @param flag {@code true} for a varargs parameter
	 * @return this generator
	 */
	public TypeDeclarationSourceGenerator setAsVarArgs(boolean flag) {
		this.isVarArgs = flag;
		return this;
	}

	boolean isParameterizable() {
		return parameters != null;
	}

	/**
	 * Adds arguments to the list in parentheses that follows the type, which this method enables.
	 *
	 * @param parameters the source code of the arguments
	 * @return this generator
	 */
	public TypeDeclarationSourceGenerator addParameter(String... parameters) {
		if (this.parameters == null) {
			setAsParameterizable(true);
		}
		this.parameters.addCode(String.join(", ", parameters));
		return this;
	}

	/**
	 * Adds arguments, made by source generators, to the list in parentheses that follows the type, which this method
	 * enables.
	 *
	 * @param parameters the generators of the arguments
	 * @return this generator
	 */
	public TypeDeclarationSourceGenerator addParameter(SourceGenerator ... parameters) {
		if (this.parameters == null) {
			setAsParameterizable(true);
		}
		for (SourceGenerator parameter : parameters) {
			this.parameters.addElement(parameter);
		}
		return this;
	}

	/**
	 * Sets the simple name of the type.
	 *
	 * @param simpleName the simple name
	 * @return this generator
	 */
	public TypeDeclarationSourceGenerator setSimpleName(String simpleName) {
		this.simpleName = simpleName;
		return this;
	}

	/**
	 * Sets whether the source code uses the fully qualified name of the type, which then is not imported.
	 *
	 * @param flag {@code true} to use the fully qualified name
	 * @return this generator
	 */
	public TypeDeclarationSourceGenerator useFullyQualifiedName(boolean flag) {
		this.useFullyQualifiedName = flag;
		return this;
	}

	String getName() {
		return name;
	}

	String getSimpleName() {
		return simpleName;
	}

	/**
	 * Adds generics to the type, such as {@code <T extends Number>}.
	 *
	 * @param generics the generics
	 * @return this generator
	 */
	public TypeDeclarationSourceGenerator addGeneric(GenericSourceGenerator... generics) {
		Optional.ofNullable(this.generics).orElseGet(() -> this.generics = new ArrayList<>());
		this.generics.addAll(Arrays.asList(generics));
		return this;
	}

	Collection<TypeDeclarationSourceGenerator> getTypeDeclarations() {
		Collection<TypeDeclarationSourceGenerator> types = new ArrayList<>();
		types.add(this);
		Optional.ofNullable(generics).ifPresent(generics -> {
			generics.forEach(generic -> {
				types.addAll(generic.getTypeDeclarations());
			});
		});
		Optional.ofNullable(this.parameters).ifPresent(parameters -> {
			types.addAll(parameters.getTypeDeclarations());
		});
		return types;
	}

	Boolean isPublic() {
		return publicFlag;
	}

	boolean useFullyQualifiedName() {
		return this.useFullyQualifiedName;
	}

	private String getParametersCode() {
		if (parameters != null && parameters.isEmpty()) {
			parameters.setDelimiters("(", ")");
		}
		return Optional.ofNullable(parameters).map(BodySourceGenerator::make).orElseGet(() -> "");
	}

	boolean isArray() {
		return
			(this.name != null && this.name.contains("[")) ||
			(this.simpleName != null && this.simpleName.contains("["));
	}

	/**
	 * Returns the source code of the declaration of the type.
	 *
	 * @return the source code
	 */
	@Override
	public String make() {
		boolean usingFullyQualifiedName = useFullyQualifiedName && this.name != null;
		String name = "";
		String arraysDelimiters = "";
		if (usingFullyQualifiedName) {
			name = this.name;
		} else if (simpleName != null) {
			name = simpleName;
		}
		if (isArray()) {
			long dimension = name.chars().filter(ch -> ch == '[').count();
			for (long i = 0; i < dimension; i++) {
				arraysDelimiters += "[]";
			}
			name = name.replace("[L", "").replace("[", "").replace("]", "").replace(";", "");
		}
		return name +
			Optional.ofNullable(generics).map(generics ->
				"<" + getOrEmpty(generics, COMMA + EMPTY_SPACE) + ">"
			).orElseGet(() -> "") +
			getParametersCode() +
			arraysDelimiters +
			(isVarArgs ? "..." : "");
	}
}