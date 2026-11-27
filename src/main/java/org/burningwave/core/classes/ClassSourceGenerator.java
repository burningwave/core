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

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;

/**
 * The generator of a class, of an interface, of an enum or of an annotation type, with its modifiers, its supertypes,
 * its members and its inner classes. For example:
 * <pre>{@code
 * ClassSourceGenerator.create(
 *     TypeDeclarationSourceGenerator.create("Greeter")
 * ).addModifier(Modifier.PUBLIC).addConcretizedType(Supplier.class).addMethod(
 *     FunctionSourceGenerator.create("get").setReturnType(Object.class)
 *     .addModifier(Modifier.PUBLIC).addBodyCodeLine("return \"Hello\";")
 * );
 * }</pre>
 */
public class ClassSourceGenerator extends SourceGenerator.Abst {

	private static final long serialVersionUID = -4865516517027747031L;

	private Collection<AnnotationSourceGenerator> annotations;
	private Collection<String> outerCode;
	private Integer modifier;
	private String classType;
	private TypeDeclarationSourceGenerator typeDeclaration;
	private String expands;
	private TypeDeclarationSourceGenerator expandedType;
	private String concretize;
	private Collection<TypeDeclarationSourceGenerator> concretizedTypes;
	private Collection<VariableSourceGenerator> enumConstants;
	private Collection<VariableSourceGenerator> fields;
	private Collection<FunctionSourceGenerator> constructors;
	private Collection<FunctionSourceGenerator> methods;
	private Collection<ClassSourceGenerator> innerClasses;
	private BodySourceGenerator staticInitializer;
	private BodySourceGenerator initializer;

	private ClassSourceGenerator(String classType, TypeDeclarationSourceGenerator typeDeclaration) {
		this.classType = classType;
		this.typeDeclaration = typeDeclaration;
	}

	TypeDeclarationSourceGenerator getTypeDeclaration() {
		return typeDeclaration;
	}

	/**
	 * Creates the generator of a class.
	 *
	 * @param type the declaration of the type of the class, with its generics
	 * @return the new generator
	 */
	public static ClassSourceGenerator create(TypeDeclarationSourceGenerator type) {
		return new ClassSourceGenerator("class", type);
	}

	/**
	 * Creates the generator of an interface.
	 *
	 * @param type the declaration of the type of the interface, with its generics
	 * @return the new generator
	 */
	public static ClassSourceGenerator createInterface(TypeDeclarationSourceGenerator type) {
		return new ClassSourceGenerator("interface", type);
	}

	/**
	 * Creates the generator of an annotation type.
	 *
	 * @param type the declaration of the type of the annotation
	 * @return the new generator
	 */
	public static ClassSourceGenerator createAnnotation(TypeDeclarationSourceGenerator type) {
		return new ClassSourceGenerator("@interface", type);
	}

	/**
	 * Creates the generator of an enum.
	 *
	 * @param type the declaration of the type of the enum
	 * @return the new generator
	 */
	public static ClassSourceGenerator createEnum(TypeDeclarationSourceGenerator type) {
		return new ClassSourceGenerator("enum", type);
	}

	/**
	 * Adds modifiers to the class, combined with the previous ones.
	 *
	 * @param modifier the modifiers, as the constants of {@link java.lang.reflect.Modifier}, such as
	 * {@code Modifier.PUBLIC}
	 * @return this generator
	 */
	public ClassSourceGenerator addModifier(Integer modifier) {
		if (this.modifier == null) {
			this.modifier = modifier;
		} else {
			this.modifier |= modifier;
		}
		return this;
	}

	Integer getModifier() {
		return this.modifier;
	}

	String getSimpleName() {
		return typeDeclaration.getSimpleName();
	}

	/**
	 * Makes the class extend another class, or the interface extend another interface.
	 *
	 * @param extendedClass the extended class
	 * @return this generator
	 */
	public ClassSourceGenerator expands(Class<?> extendedClass) {
		return expands(TypeDeclarationSourceGenerator.create(extendedClass));
	}

	/**
	 * Makes the class extend another class, or the interface extend another interface.
	 *
	 * @param expandedType the declaration of the extended type
	 * @return this generator
	 */
	public ClassSourceGenerator expands(TypeDeclarationSourceGenerator expandedType) {
		if (classType.equals("interface")) {
			this.concretize = "extends";
			return addConcretizedType(expandedType);
		} else {
			expands = "extends";
			this.expandedType = expandedType;
			return this;
		}
	}

	/**
	 * Makes the class implement interfaces, or the interface extend them: the types already added are skipped.
	 *
	 * @param concretizedTypes the interfaces
	 * @return this generator
	 */
	public ClassSourceGenerator addConcretizedType(Class<?>... concretizedTypes) {
		if (classType.equals("interface")) {
			concretize = "extends";
		} else {
			concretize = "implements";
		}
		Optional.ofNullable(this.concretizedTypes).orElseGet(() -> this.concretizedTypes = new ArrayList<>());
		for (Class<?> cls : concretizedTypes) {
			if (!isAlreadyAdded(cls.getName())) {
				this.concretizedTypes.add(TypeDeclarationSourceGenerator.create(cls));
			}
		}
		return this;
	}

	/**
	 * Makes the class implement interfaces, or the interface extend them: the types already added are skipped.
	 *
	 * @param concretizedTypes the declarations of the interfaces
	 * @return this generator
	 */
	public ClassSourceGenerator addConcretizedType(TypeDeclarationSourceGenerator... concretizedTypes) {
		if (classType.equals("interface")) {
			concretize = "extends";
		} else {
			concretize = "implements";
		}
		Optional.ofNullable(this.concretizedTypes).orElseGet(() -> this.concretizedTypes = new ArrayList<>());
		for (TypeDeclarationSourceGenerator typeDeclarationSG : concretizedTypes) {
			if (!isAlreadyAdded(typeDeclarationSG.getName())) {
				this.concretizedTypes.add(typeDeclarationSG);
			}
		}
		return this;
	}

	private boolean isAlreadyAdded(String className) {
		boolean isAlreadyAdded = false;
		for (TypeDeclarationSourceGenerator typeDeclarationSG : this.concretizedTypes) {
			if ((typeDeclarationSG.getName() != null && typeDeclarationSG.getName().equals(className))) {
				isAlreadyAdded = true;
				break;
			}
		}
		return isAlreadyAdded;
	}

	/**
	 * Sets the static initializer of the class.
	 *
	 * @param initializer the body of the static initializer
	 * @return this generator
	 */
	public ClassSourceGenerator setStaticInitializer(BodySourceGenerator initializer) {
		this.staticInitializer = initializer.setDelimiters("static {\n", "\n}").setElementPrefix("\t");
		return this;
	}

	/**
	 * Sets the instance initializer of the class.
	 *
	 * @param initializer the body of the instance initializer
	 * @return this generator
	 */
	public ClassSourceGenerator setInitializer(BodySourceGenerator initializer) {
		this.initializer = initializer.setDelimiters("{\n", "\n}").setElementPrefix("\t");
		return this;
	}

	/**
	 * Adds lines of code before the declaration of the class, such as comments.
	 *
	 * @param codes the lines of code
	 * @return this generator
	 */
	public ClassSourceGenerator addOuterCodeLine(String... codes) {
		Optional.ofNullable(this.outerCode).orElseGet(() -> this.outerCode = new ArrayList<>());
		for (String code : codes) {
			if (!this.outerCode.isEmpty()) {
				this.outerCode.add("\n" + code);
			} else {
				this.outerCode.add(code);
			}
		}
		return this;
	}

	/**
	 * Adds annotations to the class.
	 *
	 * @param annotations the annotations
	 * @return this generator
	 */
	public ClassSourceGenerator addAnnotation(AnnotationSourceGenerator... annotations) {
		Optional.ofNullable(this.annotations).orElseGet(() -> this.annotations = new ArrayList<>());
		for (AnnotationSourceGenerator annotation : annotations) {
			this.annotations.add(annotation);
		}
		return this;
	}

	/**
	 * Adds fields to the class.
	 *
	 * @param fields the generators of the fields
	 * @return this generator
	 */
	public ClassSourceGenerator addField(VariableSourceGenerator... fields) {
		Optional.ofNullable(this.fields).orElseGet(() -> this.fields = new ArrayList<>());
		for (VariableSourceGenerator field : fields) {
			field.setElementPrefix("\t");
			this.fields.add(field);
		}
		return this;
	}

	/**
	 * Adds constants to the enum: their values, set through {@link VariableSourceGenerator#setValue(String)}, become
	 * the arguments of the constants.
	 *
	 * @param enumConstants the generators of the constants
	 * @return this generator
	 */
	public ClassSourceGenerator addEnumConstant(VariableSourceGenerator... enumConstants) {
		Optional.ofNullable(this.enumConstants).orElseGet(() -> this.enumConstants = new ArrayList<>());
		for (VariableSourceGenerator enumConstant : enumConstants) {
			enumConstant.setAssignementOperator("");
			enumConstant.setDelimiter(COMMA);
			this.enumConstants.add(enumConstant);
		}
		((ArrayList<VariableSourceGenerator>)this.enumConstants).get((this.enumConstants.size() - 1)).setDelimiter(SEMICOLON);
		if (this.enumConstants.size() > 1) {
			((ArrayList<VariableSourceGenerator>)this.enumConstants).get((this.enumConstants.size() - 2)).setDelimiter(COMMA);
		}
		return this;
	}

	/**
	 * Adds constructors to the class: their name becomes the simple name of the class and they have no return type.
	 *
	 * @param constructors the generators of the constructors
	 * @return this generator
	 */
	public ClassSourceGenerator addConstructor(FunctionSourceGenerator... constructors) {
		Optional.ofNullable(this.constructors).orElseGet(() -> this.constructors = new ArrayList<>());
		for (FunctionSourceGenerator constructor : constructors) {
			this.constructors.add(constructor);
			constructor.setName(this.typeDeclaration.getSimpleName());
			constructor.setReturnType((TypeDeclarationSourceGenerator)null);
		}
		return this;
	}

	/**
	 * Adds methods to the class.
	 *
	 * @param methods the generators of the methods
	 * @return this generator
	 */
	public ClassSourceGenerator addMethod(FunctionSourceGenerator... methods) {
		Optional.ofNullable(this.methods).orElseGet(() -> this.methods = new ArrayList<>());
		for (FunctionSourceGenerator method : methods) {
			this.methods.add(method);
		}
		return this;
	}

	/**
	 * Adds inner classes to the class.
	 *
	 * @param classes the generators of the inner classes
	 * @return this generator
	 */
	public ClassSourceGenerator addInnerClass(ClassSourceGenerator... classes) {
		Optional.ofNullable(this.innerClasses).orElseGet(() -> this.innerClasses = new ArrayList<>());
		for (ClassSourceGenerator cls : classes) {
			this.innerClasses.add(cls);
		}
		return this;
	}

	private String getAnnotations() {
		return Optional.ofNullable(annotations).map(annts -> getOrEmpty(annts, "\n") +"\n").orElseGet(() -> null);
	}

	private String getFieldsCode() {
		return Optional.ofNullable(fields).map(flds -> getOrEmpty(flds, "\n")).orElseGet(() -> null);
	}

	private String getEnumConstantsCode() {
		return Optional.ofNullable(enumConstants).map(enumCnts -> "\t" + getOrEmpty(enumCnts, "\n").replace("\n", "\n\t")).orElseGet(() -> null);
	}

	private String getStaticInitializer() {
		return Optional.ofNullable(staticInitializer).map(stIn ->  "\t" + getOrEmpty(stIn).replace("\n", "\n\t")).orElseGet(() -> null);
	}

	private String getInitializer() {
		return Optional.ofNullable(initializer).map(in ->  "\t" + getOrEmpty(in).replace("\n", "\n\t")).orElseGet(() -> null);
	}

	private String getFunctionCode(Collection<FunctionSourceGenerator> functions) {
		return Optional.ofNullable(functions).map(mths -> "\t" + getOrEmpty(mths, "\n\n").replace("\n", "\n\t")).orElseGet(() -> null);
	}

	String getInnerClassesCode() {
		String innerClassesAsString = null;
		if (innerClasses != null) {
			Iterator<ClassSourceGenerator> innerClassesItr =
				innerClasses.iterator();
			innerClassesAsString = "\t";
			while(innerClassesItr.hasNext()) {
				innerClassesAsString += (innerClassesItr.next().make()).replaceAll("\n(.)", "\n\t$1");
				if (innerClassesItr.hasNext()) {
					innerClassesAsString += "\n\n\t";
				}
			}
		}
		return innerClassesAsString;
	}

	Map<String, ClassSourceGenerator> getAllInnerClasses() {
		Map<String, ClassSourceGenerator> classes = new HashMap<>();
		Optional.ofNullable(innerClasses).ifPresent(innerclasses -> {
			innerclasses.forEach(innerClass -> {
				classes.put(typeDeclaration.getSimpleName() + "$" + innerClass.typeDeclaration.getSimpleName(), innerClass);
				for (Map.Entry<String, ClassSourceGenerator> cls : innerClass.getAllInnerClasses().entrySet()) {
					classes.put(typeDeclaration.getSimpleName() + "$" + cls.getKey(), cls.getValue());
				}
			});
		});
		return classes;
	}

	/**
	 * Returns the source code of the class.
	 *
	 * @return the source code
	 */
	@Override
	public String make() {
		String annotations = getAnnotations();
		String staticInitializerCode = getStaticInitializer();
		String initializerCode = getInitializer();
		String fieldsCode = getFieldsCode();
		String enumConstantsCode = getEnumConstantsCode();
		String constructorsCode = getFunctionCode(constructors);
		String methodsCode = getFunctionCode(methods);
		String innerClassesCode = getInnerClassesCode();
		return getOrEmpty(
			getOuterCode(),
			annotations,
			Optional.ofNullable(modifier).map(mod -> Modifier.toString(this.modifier)).orElseGet(() -> null),
			!typeDeclaration.isParameterizable()? classType : "",
			typeDeclaration,
			expands,
			expandedType,
			concretize,
			getOrEmpty(concretizedTypes, ", "),
			"{",
			enumConstantsCode != null? "\n\n" + enumConstantsCode : null,
			fieldsCode != null? "\n\n" + fieldsCode : null,
			staticInitializerCode != null? "\n\n" + staticInitializerCode : null,
			initializerCode != null? "\n\n" + initializerCode : null,
			constructorsCode != null? "\n\n" + constructorsCode : null,
			methodsCode != null? "\n\n" + methodsCode : null,
			innerClassesCode != null? "\n\n" + innerClassesCode : null,
			"\n\n}"
		);

	}

	String getOuterCode() {
		return Optional.ofNullable(outerCode).map(outerCode ->
			getOrEmpty(outerCode) +"\n"
		).orElseGet(() -> null);
	}

	Collection<TypeDeclarationSourceGenerator> getTypeDeclarations() {
		Collection<TypeDeclarationSourceGenerator> types = typeDeclaration.getTypeDeclarations();
		Optional.ofNullable(staticInitializer).ifPresent(stcInit -> {
			types.addAll(stcInit.getTypeDeclarations());
		});
		Optional.ofNullable(annotations).ifPresent(annotations -> {
			for (AnnotationSourceGenerator annotation : annotations) {
				types.addAll(annotation.getTypeDeclarations());
			}
		});
		Optional.ofNullable(expandedType).ifPresent(expandedType -> {
			types.addAll(expandedType.getTypeDeclarations());
		});
		Optional.ofNullable(concretizedTypes).ifPresent(concretizedTypes -> {
			types.addAll(concretizedTypes);
			for (TypeDeclarationSourceGenerator type : concretizedTypes) {
				types.addAll(type.getTypeDeclarations());
			}
		});
		Optional.ofNullable(fields).ifPresent(fields -> {
			for (VariableSourceGenerator field : fields) {
				types.addAll(field.getTypeDeclarations());
			}
		});
		Optional.ofNullable(enumConstants).ifPresent(enumConstants -> {
			for (VariableSourceGenerator enumConstant : enumConstants) {
				types.addAll(enumConstant.getTypeDeclarations());
			}
		});
		Optional.ofNullable(constructors).ifPresent(constructors -> {
			for (FunctionSourceGenerator constructor : constructors) {
				types.addAll(constructor.getTypeDeclarations());
			}
		});
		Optional.ofNullable(methods).ifPresent(methods -> {
			for (FunctionSourceGenerator method : methods) {
				types.addAll(method.getTypeDeclarations());
			}
		});
		Optional.ofNullable(innerClasses).ifPresent(innerClasses -> {
			for (ClassSourceGenerator cls : innerClasses) {
				types.addAll(cls.getTypeDeclarations());
			}
		});
		return types;
	}
}
