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
package org.burningwave.core.iterable;


import static org.burningwave.core.assembler.StaticComponentContainer.IterableObjectHelper;
import static org.burningwave.core.assembler.StaticComponentContainer.ManagedLoggerRepository;
import static org.burningwave.core.assembler.StaticComponentContainer.Streams;

import java.io.InputStream;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import org.burningwave.core.iterable.IterableObjectHelper.ResolveConfig;


/**
 * A thread safe map of configuration properties, which notifies its listeners of every change and resolves the values
 * of its properties, placeholders included, through the {@link IterableObjectHelper}: it is the type of the
 * configurations of the library, such as the
 * {@link org.burningwave.core.assembler.StaticComponentContainer#GlobalProperties GlobalProperties}.
 * <p>
 * Putting a {@code null} value removes the property.
 */
@SuppressWarnings("unchecked")
public class Properties extends ConcurrentHashMap<Object, Object> {
	private static final long serialVersionUID = -350748766178421942L;

	/**
	 * The kinds of change notified to the listeners.
	 */
	public static enum Event {
		PUT, REMOVE
	}

	private Set<Listener> listeners;
	private String defaultValuesSeparator;

	/**
	 * Creates empty properties.
	 */
	public Properties() {
		super();
	}

	/**
	 * Creates properties that contain the entries of a map.
	 *
	 * @param defaults the map whose entries are copied
	 * @param defaultValuesSeparator the separator of the values used when resolving the properties, or {@code null} for
	 * the one of the {@link IterableObjectHelper}
	 */
	public Properties(Map<?, ?> defaults, String defaultValuesSeparator) {
		super(defaults);
		this.defaultValuesSeparator = defaultValuesSeparator;
	}

	private Set<Listener> getListeners() {
		if (listeners == null) {
			synchronized (this) {
				if (listeners == null) {
					listeners = newKeySet();
				}
			}
		}
		return listeners;
	}

	/**
	 * Loads properties from an input stream, in the format of a properties file.
	 *
	 * @param inputStreamSupplier the supplier of the input stream
	 * @return these properties
	 */
	public Properties load(Supplier<InputStream> inputStreamSupplier) {
		Streams.feelPropertiesMap(inputStreamSupplier, this);
		return this;
	}

	/**
	 * Loads properties from an input stream, in the format of a properties file.
	 *
	 * @param inputStream the input stream
	 * @return these properties
	 */
	public Properties load(InputStream inputStream) {
		Streams.feelPropertiesMap(inputStream, this);
		return this;
	}

	/**
	 * Returns the separator of the values used when resolving the properties.
	 *
	 * @return the separator
	 */
	public String getDefaultValuesSeparator() {
		return this.defaultValuesSeparator != null ? this.defaultValuesSeparator : IterableObjectHelper.getDefaultValuesSeparator();
	}

    /**
     * Sets a property, as {@link #put(Object, Object)} does.
     *
     * @param key the key
     * @param value the value
     * @return the previous value, or {@code null}
     */
    public Object setProperty(String key, String value) {
        return put(key, value);
    }

    /**
     * Returns the value of a property as it is, without resolving it.
     *
     * @param key the key
     * @return the value, or {@code null} if the property is not set
     */
    public String getProperty(String key) {
        return (String)get(key);
    }

////////////////////

	/**
	 * Resolves the value of a property, replacing its placeholders: see
	 * {@link IterableObjectHelper#resolveValue(IterableObjectHelper.ResolveConfig.ForNamedKey)}.
	 *
	 * @param <T> the type of the value
	 * @param key the key
	 * @return the value, or {@code null} if the property is not set
	 */
	public <T> T resolveValue(String key) {
		return IterableObjectHelper.resolveValue(
			ResolveConfig.forNamedKey(key)
			.on(this)
			.withDefaultValueSeparator(defaultValuesSeparator)
		);
	}

	/**
	 * Resolves the values of a property, replacing its placeholders and splitting it through the values separator.
	 *
	 * @param <T> the type of the values
	 * @param key the key
	 * @return the values
	 */
	public <T> Collection<T> resolveValues(String key) {
		return IterableObjectHelper.resolveValues(
			ResolveConfig.forNamedKey(key)
			.on(this)
			.withDefaultValueSeparator(defaultValuesSeparator)
		);
	}

	/**
	 * Resolves the value of a property as a string, replacing its placeholders.
	 *
	 * @param key the key
	 * @return the value, or {@code null} if the property is not set
	 */
	public String resolveStringValue(String key) {
		return IterableObjectHelper.resolveStringValue(
			ResolveConfig.forNamedKey(key)
			.on(this)
			.withDefaultValueSeparator(defaultValuesSeparator)
		);
	}

	/**
	 * Resolves the values of a property as strings, replacing its placeholders and splitting it through the values
	 * separator.
	 *
	 * @param key the key
	 * @return the values
	 */
	public Collection<String> resolveStringValues(String key) {
		return IterableObjectHelper.resolveStringValues(
			ResolveConfig.forNamedKey(key)
			.on(this)
			.withDefaultValueSeparator(defaultValuesSeparator)
		);
	}

////////////////////

	/**
	 * Resolves the value of a property, replacing its placeholders: see
	 * {@link IterableObjectHelper#resolveValue(IterableObjectHelper.ResolveConfig.ForNamedKey)}. The default values are
	 * used for the property, and for its placeholders, when they are not in these properties.
	 *
	 * @param <T> the type of the value
	 * @param key the key
	 * @param defaultValues the default values
	 * @return the value, or {@code null} if the property is not set
	 */
	public <T> T resolveValue(String key, Map<?, ?> defaultValues) {
		return IterableObjectHelper.resolveValue(
			ResolveConfig.forNamedKey(key)
			.on(this)
			.withDefaultValueSeparator(defaultValuesSeparator)
			.withDefaultValues(defaultValues)
		);
	}

	/**
	 * Resolves the values of a property, replacing its placeholders and splitting it through the values separator. The
	 * default values are used for the property, and for its placeholders, when they are not in these properties.
	 *
	 * @param <T> the type of the values
	 * @param key the key
	 * @param defaultValues the default values
	 * @return the values
	 */
	public <T> Collection<T> resolveValues(String key, Map<?, ?> defaultValues) {
		return IterableObjectHelper.resolveValues(
			ResolveConfig.forNamedKey(key)
			.on(this)
			.withDefaultValueSeparator(defaultValuesSeparator)
			.withDefaultValues(defaultValues)
		);
	}

	/**
	 * Resolves the value of a property as a string, replacing its placeholders. The default values are used for the
	 * property, and for its placeholders, when they are not in these properties.
	 *
	 * @param key the key
	 * @param defaultValues the default values
	 * @return the value, or {@code null} if the property is not set
	 */
	public String resolveStringValue(String key, Map<?, ?> defaultValues) {
		return IterableObjectHelper.resolveStringValue(
			ResolveConfig.forNamedKey(key)
			.on(this)
			.withDefaultValueSeparator(defaultValuesSeparator)
			.withDefaultValues(defaultValues)
		);
	}

	/**
	 * Resolves the values of a property as strings, replacing its placeholders and splitting it through the values
	 * separator. The default values are used for the property, and for its placeholders, when they are not in these
	 * properties.
	 *
	 * @param key the key
	 * @param defaultValues the default values
	 * @return the values
	 */
	public Collection<String> resolveStringValues(String key, Map<?, ?> defaultValues) {
		return IterableObjectHelper.resolveStringValues(
			ResolveConfig.forNamedKey(key)
			.on(this)
			.withDefaultValueSeparator(defaultValuesSeparator)
			.withDefaultValues(defaultValues)
		);
	}

////////////////////

	/**
	 * Resolves the value of a property, replacing its placeholders: see
	 * {@link IterableObjectHelper#resolveValue(IterableObjectHelper.ResolveConfig.ForNamedKey)}.
	 *
	 * @param <T> the type of the value
	 * @param key the key
	 * @param valuesSeparator the separator of the values
	 * @return the value, or {@code null} if the property is not set
	 */
	public <T> T resolveValue(String key, String valuesSeparator) {
		return IterableObjectHelper.resolveValue(
			ResolveConfig.forNamedKey(key)
			.on(this)
			.withValuesSeparator(valuesSeparator)
			.withDefaultValueSeparator(defaultValuesSeparator)
		);
	}

	/**
	 * Resolves the values of a property, replacing its placeholders and splitting it through the values separator.
	 *
	 * @param <T> the type of the values
	 * @param key the key
	 * @param valuesSeparator the separator of the values
	 * @return the values
	 */
	public <T> Collection<T> resolveValues(String key, String valuesSeparator) {
		return IterableObjectHelper.resolveValues(
			ResolveConfig.forNamedKey(key)
			.on(this)
			.withValuesSeparator(valuesSeparator)
			.withDefaultValueSeparator(defaultValuesSeparator)
		);
	}

	/**
	 * Resolves the value of a property as a string, replacing its placeholders.
	 *
	 * @param key the key
	 * @param valuesSeparator the separator of the values
	 * @return the value, or {@code null} if the property is not set
	 */
	public String resolveStringValue(String key, String valuesSeparator) {
		return IterableObjectHelper.resolveStringValue(
			ResolveConfig.forNamedKey(key)
			.on(this)
			.withValuesSeparator(valuesSeparator)
			.withDefaultValueSeparator(defaultValuesSeparator)
		);
	}

	/**
	 * Resolves the values of a property as strings, replacing its placeholders and splitting it through the values
	 * separator.
	 *
	 * @param key the key
	 * @param valuesSeparator the separator of the values
	 * @return the values
	 */
	public Collection<String> resolveStringValues(String key, String valuesSeparator) {
		return IterableObjectHelper.resolveStringValues(
			ResolveConfig.forNamedKey(key)
			.on(this)
			.withValuesSeparator(valuesSeparator)
			.withDefaultValueSeparator(defaultValuesSeparator)
		);
	}

////////////////////

	/**
	 * Resolves the value of a property, replacing its placeholders: see
	 * {@link IterableObjectHelper#resolveValue(IterableObjectHelper.ResolveConfig.ForNamedKey)}.
	 *
	 * @param <T> the type of the value
	 * @param key the key
	 * @param valuesSeparator the separator of the values
	 * @param deleteUnresolvedPlaceHolder {@code true} to remove the values that contain placeholders that cannot be
	 * resolved
	 * @return the value, or {@code null} if the property is not set
	 */
	public <T> T resolveValue(String key, String valuesSeparator, boolean deleteUnresolvedPlaceHolder) {
		return IterableObjectHelper.resolveValue(
			ResolveConfig.forNamedKey(key)
			.on(this)
			.withValuesSeparator(valuesSeparator)
			.withDefaultValueSeparator(defaultValuesSeparator)
			.deleteUnresolvedPlaceHolder(deleteUnresolvedPlaceHolder)
		);
	}

	/**
	 * Resolves the values of a property, replacing its placeholders and splitting it through the values separator.
	 *
	 * @param <T> the type of the values
	 * @param key the key
	 * @param valuesSeparator the separator of the values
	 * @param deleteUnresolvedPlaceHolder {@code true} to remove the values that contain placeholders that cannot be
	 * resolved
	 * @return the values
	 */
	public <T> Collection<T> resolveValues(String key, String valuesSeparator, boolean deleteUnresolvedPlaceHolder) {
		return IterableObjectHelper.resolveValues(
			ResolveConfig.forNamedKey(key)
			.on(this)
			.withValuesSeparator(valuesSeparator)
			.withDefaultValueSeparator(defaultValuesSeparator)
			.deleteUnresolvedPlaceHolder(deleteUnresolvedPlaceHolder)
		);
	}

	/**
	 * Resolves the value of a property as a string, replacing its placeholders.
	 *
	 * @param key the key
	 * @param valuesSeparator the separator of the values
	 * @param deleteUnresolvedPlaceHolder {@code true} to remove the values that contain placeholders that cannot be
	 * resolved
	 * @return the value, or {@code null} if the property is not set
	 */
	public String resolveStringValue(String key, String valuesSeparator, boolean deleteUnresolvedPlaceHolder) {
		return IterableObjectHelper.resolveStringValue(
			ResolveConfig.forNamedKey(key)
			.on(this)
			.withValuesSeparator(valuesSeparator)
			.withDefaultValueSeparator(defaultValuesSeparator)
			.deleteUnresolvedPlaceHolder(deleteUnresolvedPlaceHolder)
		);
	}

	/**
	 * Resolves the values of a property as strings, replacing its placeholders and splitting it through the values
	 * separator.
	 *
	 * @param key the key
	 * @param valuesSeparator the separator of the values
	 * @param deleteUnresolvedPlaceHolder {@code true} to remove the values that contain placeholders that cannot be
	 * resolved
	 * @return the values
	 */
	public Collection<String> resolveStringValues(String key, String valuesSeparator, boolean deleteUnresolvedPlaceHolder) {
		return IterableObjectHelper.resolveStringValues(
			ResolveConfig.forNamedKey(key)
			.on(this)
			.withValuesSeparator(valuesSeparator)
			.withDefaultValueSeparator(defaultValuesSeparator)
			.deleteUnresolvedPlaceHolder(deleteUnresolvedPlaceHolder)
		);
	}

////////////////////


	/**
	 * Returns the placeholders that the value of a property contains, directly or through other placeholders.
	 *
	 * @param propertyName the key of the property
	 * @return the placeholders
	 */
	public Collection<String> getAllPlaceHolders(String propertyName) {
		return IterableObjectHelper.getAllPlaceHolders(this, propertyName);
	}

	/**
	 * Sets a property and notifies the listeners: a {@code null} value removes the property.
	 *
	 * @param key the key
	 * @param value the value, or {@code null} to remove the property
	 * @return the previous value, or {@code null}
	 */
	@Override
	public synchronized Object put(Object key, Object value) {
		Object oldValue = null;
		if (value != null) {
			oldValue = super.put(key, value);
		} else {
			oldValue = super.remove(key);
		}
		notifyChange(Event.PUT, key, value, oldValue);
		return oldValue;
	}

	/**
	 * Removes a property and notifies the listeners.
	 *
	 * @param key the key
	 * @return the removed value, or {@code null}
	 */
	@Override
	public synchronized Object remove(Object key) {
		Object removed = super.remove(key);
		notifyChange(Event.REMOVE, key, null, removed);
		return removed;
	}

	/**
	 * Copies these properties into a new map.
	 *
	 * @param mapSupplier the supplier of the new map
	 * @return the new map
	 */
	public Map<Object, Object> toMap(Supplier<Map<Object, Object>> mapSupplier) {
		Map<Object, Object> allValues = mapSupplier.get();
		allValues.putAll(this);
		return allValues;
	}

	/**
	 * Formats these properties as a list of key and value pairs, sorted by key.
	 *
	 * @return the formatted text
	 */
	public String toSimplePrettyString() {
		return toSimplePrettyString(0);
	}

	/**
	 * Formats these properties as a list of key and value pairs, sorted by key.
	 *
	 * @param marginTabCount the number of tabs before each line
	 * @return the formatted text
	 */
	public String toSimplePrettyString(int marginTabCount) {
		return IterableObjectHelper.toString(toMap(TreeMap::new), marginTabCount);
	}

	/**
	 * Formats these properties as in a properties file, sorted by key.
	 *
	 * @return the formatted text
	 */
	public String toPrettyString() {
		return toPrettyString(0);
	}

	/**
	 * Formats these properties as in a properties file, sorted by key.
	 *
	 * @param marginTabCount the number of tabs before each line
	 * @return the formatted text
	 */
	public String toPrettyString(int marginTabCount) {
		return IterableObjectHelper.toPrettyString(toMap(TreeMap::new), getDefaultValuesSeparator(), marginTabCount);
	}

	private void notifyChange(Event event, Object key, Object newValue, Object oldValue) {
		for (Listener listener : getListeners()) {
			try  {
				listener.processChangeNotification(this, event, key, newValue, oldValue);
			} catch (Throwable exc){
				ManagedLoggerRepository.logError(getClass()::getName, "Exception occurred while notifying: " + event.name() + " -> (" + key + " - " + newValue + ") to " + listener, exc);
			}
		}
	}

	/**
	 * A listener of the changes of {@link Properties}: the components of the library implement it to apply the changes
	 * of their configuration.
	 */
	public static interface Listener {


		/**
		 * Registers this listener to some properties.
		 *
		 * @param <L> the type of this listener
		 * @param properties the properties
		 * @return this listener
		 */
		public default <L extends Listener> L listenTo(Properties properties) {
			properties.getListeners().add(this);
			return (L)this;
		}

		/**
		 * Unregisters this listener from some properties.
		 *
		 * @param <L> the type of this listener
		 * @param properties the properties
		 * @return this listener
		 */
		public default <L extends Listener> L unregister(Properties properties) {
			properties.getListeners().remove(this);
			return (L)this;
		}

		/**
		 * Registers this listener to a map if it is a {@link Properties} object.
		 *
		 * @param <L> the type of this listener
		 * @param map the map
		 * @return this listener, or {@code null} if the map is not a {@link Properties} object
		 */
		public default <L extends Listener> L checkAndListenTo(Map<?, ?> map) {
			if (map instanceof Properties) {
				this.listenTo((Properties)map);
				return (L)this;
			}
			return null;
		}

		/**
		 * Unregisters this listener from a map if it is a {@link Properties} object.
		 *
		 * @param <L> the type of this listener
		 * @param map the map
		 * @return this listener, or {@code null} if the map is not a {@link Properties} object
		 */
		public default <L extends Listener> L checkAndUnregister(Map<?, ?> map) {
			if (map instanceof Properties) {
				this.unregister((Properties)map);
				return (L)this;
			}
			return null;
		}

		/**
		 * Receives a change of the properties: it does nothing by default.
		 *
		 * @param <K> the type of the keys
		 * @param <V> the type of the values
		 * @param properties the properties that changed
		 * @param event the kind of change
		 * @param key the key of the property that changed
		 * @param newValue the new value
		 * @param previousValue the previous value
		 */
		public default <K, V>void processChangeNotification(Properties properties, Event event, K key, V newValue, V previousValue) {

		}

	}

}