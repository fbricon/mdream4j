/*
 * Copyright (c) 2026 mdream4j contributors.
 *
 * Licensed under the MIT License. See LICENSE in the project root.
 */
package io.github.mdream4j;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Frontmatter plugin: emit YAML frontmatter extracted from {@code <head>}
 * metadata.
 */
public final class Frontmatter {

  private final Map<String, String> additionalFields;
  private final List<String> metaFields;

  private Frontmatter(Builder builder) {
    this.additionalFields =
        Collections.unmodifiableMap(new LinkedHashMap<>(builder.additionalFields));
    this.metaFields = Collections.unmodifiableList(new ArrayList<>(builder.metaFields));
  }

  /**
   * Enables the plugin with default metadata extraction.
   *
   * @return the default configuration
   */
  public static Frontmatter defaults() {
    return builder().build();
  }

  /**
   * Enables the plugin and extracts the given extra {@code <meta>} names.
   *
   * @param fields the extra meta names; must not be {@code null} or contain {@code null}
   * @return the configuration
   */
  public static Frontmatter withMetaFields(String... fields) {
    return builder().metaFields(fields).build();
  }

  /**
   * Returns a builder for a frontmatter configuration.
   *
   * @return a new builder
   */
  public static Builder builder() {
    return new Builder();
  }

  /**
   * Extra key/value pairs appended to the frontmatter.
   *
   * @return an unmodifiable map of additional fields
   */
  public Map<String, String> additionalFields() {
    return additionalFields;
  }

  /**
   * Additional meta names to extract beyond the defaults.
   *
   * @return an unmodifiable list of meta names
   */
  public List<String> metaFields() {
    return metaFields;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof Frontmatter)) {
      return false;
    }
    Frontmatter other = (Frontmatter) o;
    return additionalFields.equals(other.additionalFields) && metaFields.equals(other.metaFields);
  }

  @Override
  public int hashCode() {
    return Objects.hash(additionalFields, metaFields);
  }

  @Override
  public String toString() {
    return "Frontmatter{additionalFields=" + additionalFields
        + ", metaFields=" + metaFields + '}';
  }

  /** Builder for {@link Frontmatter}. */
  public static final class Builder {

    private final Map<String, String> additionalFields = new LinkedHashMap<>();
    private final List<String> metaFields = new ArrayList<>();

    private Builder() {}

    /**
     * Adds an extra frontmatter field.
     *
     * @param name the field name; must not be {@code null}
     * @param value the field value; must not be {@code null}
     * @return this builder
     */
    public Builder field(String name, String value) {
      additionalFields.put(
          Objects.requireNonNull(name, "name"), Objects.requireNonNull(value, "value"));
      return this;
    }

    /**
     * Adds extra {@code <meta>} names to extract.
     *
     * @param fields the meta names; must not be {@code null} or contain {@code null}
     * @return this builder
     */
    public Builder metaFields(String... fields) {
      Objects.requireNonNull(fields, "fields");
      for (String field : fields) {
        metaFields.add(Objects.requireNonNull(field, "field"));
      }
      return this;
    }

    /**
     * Builds an immutable {@link Frontmatter}.
     *
     * @return the new configuration
     */
    public Frontmatter build() {
      return new Frontmatter(this);
    }
  }
}
