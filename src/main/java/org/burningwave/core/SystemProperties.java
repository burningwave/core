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
package org.burningwave.core;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * A copy of the system properties of the JVM, which can be refreshed: the values set through it are also set in the
 * system properties. The instance is supplied by
 * {@link org.burningwave.core.assembler.StaticComponentContainer#SystemProperties}.
 */
public class SystemProperties {
	Map<String, String> systemProperties;

	private SystemProperties() {
		systemProperties = new ConcurrentHashMap<String, String>();
		refresh();
	}

	/**
	 * Returns the instance.
	 *
	 * @return the instance
	 */
	public final static SystemProperties getInstance() {
		return Holder.getSystemPropertiesInstance();
	}

	/**
	 * Returns the value of a property in the copy.
	 *
	 * @param key the key of the property
	 * @return the value, or {@code null} if the copy does not contain the property
	 */
	public String get(String key) {
		return systemProperties.get(key);
	}

	/**
	 * Returns the value of a property in the copy, or a default value.
	 *
	 * @param key the key of the property
	 * @param defaultValue the value returned if the copy does not contain the property
	 * @return the value, or the default value
	 */
	public String get(String key, String defaultValue) {
		String value = systemProperties.get(key);
		return value != null ? value : defaultValue;
	}

	/**
	 * Sets a property in the system properties and in the copy.
	 *
	 * @param key the key of the property
	 * @param value the value of the property
	 * @return the previous value in the copy, or {@code null}
	 */
	public String put(String key, String value) {
		java.util.Properties properties;
		synchronized (properties = System.getProperties()) {
			properties.setProperty(key,  value);
		}
		return systemProperties.put(key, value);
	}

	/**
	 * Reloads the copy from the system properties.
	 *
	 * @return this instance
	 */
	public SystemProperties refresh() {
		java.util.Properties properties;
		synchronized (properties = System.getProperties()) {
			systemProperties.clear();
			for (Map.Entry<Object, Object> entry : properties.entrySet()) {
				systemProperties.put((String)entry.getKey(), (String)entry.getValue());
			}
		}
		return this;
	}

	/**
	 * Performs an action on each property of the copy.
	 *
	 * @param consumer the action, which receives the key and the value of the property
	 */
	public void forEach(BiConsumer<String, String> consumer) {
		for (Map.Entry<String, String> entry : systemProperties.entrySet()) {
			consumer.accept(entry.getKey(), entry.getValue());
		}
	}

	private static class Holder {
		private static final SystemProperties INSTANCE = new SystemProperties();

		private static SystemProperties getSystemPropertiesInstance() {
			return INSTANCE;
		}
	}
}