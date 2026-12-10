/*
 *               In the name of Allah
 * This file is part of The Zekr Project. Use is subject to
 * license terms.
 *
 * Author:         Mohsen Saboorian
 * Start Date:     Oct 14, 2004
 */

package net.sf.zekr.engine.template;

import java.io.StringWriter;
import java.io.Writer;
import java.util.Iterator;
import java.util.Map;
import java.util.Map.Entry;


import org.apache.velocity.Template;
import org.apache.velocity.VelocityContext;
import org.apache.velocity.app.VelocityEngine;

/**
 * An adapter class for velocity template engine.<br>
 * This class is not singleton due to thread-safety issues. A call to {@link #getInstance()} simply returns a
 * new instance.
 * 
 * @author Mohsen Saboorian
 */
public class TemplateEngine {
	private static final VelocityEngine VELOCITY = createEngine();
	private final VelocityContext context = new VelocityContext();

	private static VelocityEngine createEngine() {
		VelocityEngine engine = new VelocityEngine();
		engine.setProperty("resource.loaders", "classpath");
		engine.setProperty("resource.loader.classpath.class",
				"org.apache.velocity.runtime.resource.loader.ClasspathResourceLoader");
		engine.setProperty("engine.space_gobbling", "bc");
		engine.setProperty("directive.if.empty_check", false);
		engine.setProperty("parser.allow_hyphen_in_identifiers", true);
		engine.setProperty("velocimacro.enable_bc_mode", true);
		engine.setProperty("introspector.uberspect.class",
				"org.apache.velocity.util.introspection.SecureUberspector");
		engine.init();
		return engine;
	}

	/**
	 * @return a new template engine instance.
	 */
	public static TemplateEngine getInstance() {
		return new TemplateEngine();
	}

	/**
	 * Add a key-value pair to the template engine context.
	 * 
	 * @param key
	 * @param value
	 */
	public void put(String key, Object value) {
		context.put(key, value);
	}

	/**
	 * Add a key-value pair to the template engine context. value should be of type <code>String</code>.
	 * 
	 * @param key
	 * @param value
	 */
	public void putWrappedString(String key, String value) {
		context.put(key, value);
	}

	/**
	 * Add a collection of key-value pairs to the template engine context. Keys should be of type
	 * <code>String</code>.
	 */
	public void putAll(Map<String, Object> map) {
		for (Iterator<Entry<String, Object>> iter = map.entrySet().iterator(); iter.hasNext();) {
			Entry<String, Object> entry = iter.next();
			context.put(entry.getKey(), entry.getValue());
		}
	}

	/**
	 * @param name the file name of the desired template
	 * @return the result <code>String</code> after the context map is merged (applied) into the source
	 *         template file.
	 * @throws Exception
	 */
	public String getUpdated(String name) throws Exception {
		Template template = VELOCITY.getTemplate(name, "UTF-8");
		Writer writer = new StringWriter();
		template.merge(context, writer);
		return writer.toString();
	}

}
