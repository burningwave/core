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
import static org.burningwave.core.assembler.StaticComponentContainer.Driver;
import static org.burningwave.core.assembler.StaticComponentContainer.Fields;
import static org.burningwave.core.assembler.StaticComponentContainer.Methods;
import static org.burningwave.core.assembler.StaticComponentContainer.Strings;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import org.burningwave.core.function.TriConsumer;

/**
 * Exports and opens the packages of the modules of the boot layer to other modules, by changing the internal state of
 * the modules, so that they are accessible also through reflection. It works from Java 9: the component is supplied by
 * {@link org.burningwave.core.assembler.StaticComponentContainer#Modules}, which is {@code null} on Java 8.
 */
@SuppressWarnings("unchecked")
public class Modules {
	private Class<?> moduleClass;
	private Set<?> allSet = new HashSet<>();
	private Set<?> everyOneSet = new HashSet<>();
	private Set<?> allUnnamedSet = new HashSet<>();
	private Map<String, ?> nameToModule;

	Modules() {
		try {
			moduleClass = Driver.getClassByName(
				"java.lang.Module", false,
				Classes.getClassLoader(this.getClass()),
				this.getClass()
			);
			Class<?> moduleLayerClass = Driver.getClassByName(
				"java.lang.ModuleLayer", false,
				Classes.getClassLoader(this.getClass()),
				this.getClass()
			);
			Object moduleLayer = Methods.invokeStaticDirect(moduleLayerClass, "boot");
			nameToModule = Fields.getDirect(moduleLayer, "nameToModule");
			allSet = new HashSet<>();
			allSet.add(Fields.getStaticDirect(moduleClass, "ALL_UNNAMED_MODULE"));
			allSet.add(Fields.getStaticDirect(moduleClass, "EVERYONE_MODULE"));
			everyOneSet = new HashSet<>();
			everyOneSet.add(Fields.getStaticDirect(moduleClass, "EVERYONE_MODULE"));
			allUnnamedSet = new HashSet<>();
			allUnnamedSet.add(Fields.getStaticDirect(moduleClass, "ALL_UNNAMED_MODULE"));
		} catch (Throwable exc) {
			org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(exc);
		}
	}

	/**
	 * Creates the component. Usually it is not called directly: the component is supplied by
	 * {@link org.burningwave.core.assembler.StaticComponentContainer#Modules}.
	 *
	 * @return the new component
	 */
	public static Modules create() {
		return new Modules();
	}

	/**
	 * Exports and opens all the packages of all the modules of the boot layer to all the modules.
	 */
	public void exportAllToAll() {
		try {
			nameToModule.forEach((name, module) -> {
				((Set<String>)Methods.invokeDirect(module, "getPackages")).forEach(pkgName -> {
					exportToAll("exportedPackages", module, pkgName);
					exportToAll("openPackages", module, pkgName);
				});
			});
		} catch (Throwable exc) {
			org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(exc);
		}
	}


	/**
	 * Exports and opens all the packages of a module to all the unnamed modules.
	 *
	 * @param name the name of the module
	 * @throws NotFoundException if the boot layer has no module with that name
	 */
	public void exportToAllUnnamed(String name) {
		exportTo(name, this::exportToAllUnnamed);
	}


	/**
	 * Exports and opens all the packages of a module to all the modules.
	 *
	 * @param name the name of the module
	 * @throws NotFoundException if the boot layer has no module with that name
	 */
	public void exportToAll(String name) {
		exportTo(name, this::exportToAll);
	}


	/**
	 * Exports and opens some packages of a module to another module.
	 *
	 * @param moduleFromName the name of the module that contains the packages
	 * @param moduleToName the name of the module to which the packages are exported
	 * @param packageNames the names of the packages
	 * @throws NotFoundException if the boot layer has no module with one of the given names
	 * @throws PackageNotFoundException if a package is not in the module
	 */
	public void exportPackage(String moduleFromName, String moduleToName, String... packageNames) {
		Object moduleFrom = checkAndGetModule(moduleFromName);
		Object moduleTo = checkAndGetModule(moduleToName);
		exportPackage(moduleFrom, moduleTo, packageNames);
	}


	/**
	 * Exports and opens some packages of a module to all the modules.
	 *
	 * @param moduleFromName the name of the module that contains the packages
	 * @param packageNames the names of the packages
	 * @throws NotFoundException if the boot layer has no module with that name
	 * @throws PackageNotFoundException if a package is not in the module
	 */
	public void exportPackageToAll(String moduleFromName, String... packageNames) {
		Object moduleFrom = checkAndGetModule(moduleFromName);
		exportPackage(moduleFrom, everyOneSet.iterator().next(), packageNames);
	}


	/**
	 * Exports and opens some packages of a module to all the unnamed modules.
	 *
	 * @param moduleFromName the name of the module that contains the packages
	 * @param packageNames the names of the packages
	 * @throws NotFoundException if the boot layer has no module with that name
	 * @throws PackageNotFoundException if a package is not in the module
	 */
	public void exportPackageToAllUnnamed(String moduleFromName, String... packageNames) {
		Object moduleFrom = checkAndGetModule(moduleFromName);
		exportPackage(moduleFrom, allUnnamedSet.iterator().next(), packageNames);
	}


	/**
	 * Exports and opens all the packages of a module to another module.
	 *
	 * @param moduleFromName the name of the module that contains the packages
	 * @param moduleToName the name of the module to which the packages are exported
	 * @throws NotFoundException if the boot layer has no module with one of the given names
	 */
	public void export(String moduleFromName, String moduleToName) {
		try {
			Object moduleFrom = checkAndGetModule(moduleFromName);
			Object moduleTo = checkAndGetModule(moduleToName);
			((Set<String>)Methods.invokeDirect(moduleFrom, "getPackages")).forEach(pkgName -> {
				export("exportedPackages", moduleFrom, pkgName, moduleTo);
				export("openPackages", moduleFrom, pkgName, moduleTo);
			});
		} catch (Throwable exc) {
			org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(exc);
		}
	}


	void exportPackage(Object moduleFrom, Object moduleTo, String... packageNames) {
		Set<String> modulePackages = Methods.invokeDirect(moduleFrom, "getPackages");
		Stream.of(packageNames).forEach(pkgName -> {
			if (!modulePackages.contains(pkgName)) {
				throw new PackageNotFoundException(
					Strings.compile("Package {} not found in module {}", pkgName, Fields.getDirect(moduleFrom, "name"))
				);
			}
			export("exportedPackages", moduleFrom, pkgName, moduleTo);
			export("openPackages", moduleFrom, pkgName, moduleTo);
		});
	}


	Object checkAndGetModule(String name) {
		Object module = nameToModule.get(name);
		if (module == null) {
			throw new NotFoundException(Strings.compile("Module named name {} not found", name));
		}
		return module;
	}

	void exportTo(String name, TriConsumer<String, Object, String> exporter) {
		try {
			Object module = checkAndGetModule(name);
			((Set<String>)Methods.invokeDirect(module, "getPackages")).forEach(pkgName -> {
				exporter.accept("exportedPackages", module, pkgName);
				exporter.accept("openPackages", module, pkgName);
			});
		} catch (Throwable exc) {
			org.burningwave.core.assembler.StaticComponentContainer.Driver.throwException(exc);
		}
	}


	void exportToAll(String fieldName, Object module, String pkgName) {
		Map<String, Set<?>> pckgForModule = Fields.getDirect(module, fieldName);
		if (pckgForModule == null) {
			pckgForModule = new HashMap<>();
			Fields.setDirect(module, fieldName, pckgForModule);
		}
		pckgForModule.put(pkgName, allSet);
		if (fieldName.startsWith("exported")) {
			Methods.invokeStaticDirect(moduleClass, "addExportsToAll0", module, pkgName);
		}
	}


	void exportToAllUnnamed(String fieldName, Object module, String pkgName) {
		Map<String, Set<?>> pckgForModule = Fields.getDirect(module, fieldName);
		if (pckgForModule == null) {
			pckgForModule = new HashMap<>();
			Fields.setDirect(module, fieldName, pckgForModule);
		}
		pckgForModule.put(pkgName, allUnnamedSet);
		if (fieldName.startsWith("exported")) {
			Methods.invokeStaticDirect(moduleClass, "addExportsToAllUnnamed0", module, pkgName);
		}
	}

	void export(String fieldName, Object moduleFrom, String pkgName, Object moduleTo) {
		Map<String, Set<?>> pckgForModule = Fields.getDirect(moduleFrom, fieldName);
		if (pckgForModule == null) {
			pckgForModule = new HashMap<>();
			Fields.setDirect(moduleFrom, fieldName, pckgForModule);
		}
		Set<Object> moduleSet = (Set<Object>)pckgForModule.get(pkgName);
		if (!(moduleSet instanceof HashSet)) {
			if (moduleSet != null) {
				moduleSet = new HashSet<>(moduleSet);
			} else {
				moduleSet = new HashSet<>();
			}
			pckgForModule.put(pkgName, moduleSet);
		}
		moduleSet.add(moduleTo);
		if (fieldName.startsWith("exported")) {
			Methods.invokeStaticDirect(moduleClass, "addExports0", moduleFrom, pkgName, moduleTo);
		}
	}


	/**
	 * Thrown when the boot layer has no module with a given name.
	 */
	public static class NotFoundException extends RuntimeException {

		private static final long serialVersionUID = 3095842376538548262L;

		/**
		 * Creates the exception with a message.
		 *
		 * @param message the message
		 */
		public NotFoundException(String message) {
	        super(message);
	    }

	}

	/**
	 * Thrown when a module does not contain a given package.
	 */
	public static class PackageNotFoundException extends RuntimeException {

		private static final long serialVersionUID = 7545728769111299062L;

		/**
		 * Creates the exception with a message.
		 *
		 * @param message the message
		 */
		public PackageNotFoundException(String message) {
	        super(message);
	    }

	}
}
