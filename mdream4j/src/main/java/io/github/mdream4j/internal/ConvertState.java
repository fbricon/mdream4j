/*
 * Copyright (c) 2026 mdream4j contributors.
 *
 * Licensed under the MIT License. See LICENSE in the project root.
 */
package io.github.mdream4j.internal;

import io.github.mdream4j.Clean;
import io.github.mdream4j.Filter;
import io.github.mdream4j.Options;
import io.github.mdream4j.OutputFormat;
import io.github.mdream4j.Plugins;
import io.github.mdream4j.TagOverride;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Mutable conversion state. Mirrors Rust {@code convert::ConvertState}.
 *
 * <p>Rust splits the methods over {@code convert/mod.rs}, {@code parse.rs} and {@code output.rs};
 * this port keeps the fields in one class and the method bodies in {@link ParseOps} and {@link
 * OutputOps}.
 */
final class ConvertState {

  // === Options and derived flags ===

  final Options options;
  /** Mutable copy of {@link Options#origin()}: the first usable {@code <base href>} replaces it. */
  String origin;
  final OutputFormat format;
  final boolean plainText;
  final boolean htmlFormat;
  final int wrapWidth;
  final long maxNodeBytes;
  /** {@link #maxNodeBytes} clamped to the port's {@code int} buffer budgets. */
  final int maxNodeBytesInt;

  final boolean hasPlugins;
  final boolean hasTailwind;
  final boolean hasIsolateMain;
  final boolean hasFrontmatter;
  final boolean hasFilter;
  final boolean hasExtraction;
  final boolean hasTagOverrides;
  final boolean attrsForceAll;

  // === Parser state ===

  final int[] depthMap = new int[Consts.MAX_TAG_ID];
  boolean rawHtmlBlockOpen;
  boolean rawHtmlNeedsBoundary;
  boolean pendingRawHtmlBoundary;
  int depth;
  boolean hasEncodedHtmlEntity;
  /**
   * Offsets in {@link #parseTextBuffer} where a discarded token split the run: a character
   * reference left open there must end, so the decode reads the text on each side apart.
   */
  final List<Integer> entitySeals = new ArrayList<>(4);
  boolean lastCharWasWhitespace = true;
  boolean textBufferContainsWhitespace;
  boolean textBufferContainsNonWhitespace;
  boolean textNodeExhausted;
  int textBufferBatchableLen;
  int textRunNextFlush = TEXT_RUN_FLUSH_THRESHOLD;
  boolean textBufferHasInlineGfmHazard;
  /** Length of {@link #parseTextBuffer} already covered by {@link #textBufferMeasuredBytes}. */
  int textBufferMeasuredLength;
  /** Cached UTF-8 byte length of {@link #parseTextBuffer}'s measured prefix. */
  long textBufferMeasuredBytes;
  boolean justClosedTag;
  boolean isFirstTextInElement;
  boolean inNonNesting;
  /**
   * Body bytes of the open raw-text element took the general text path, which leaves the whitespace
   * run open after a whitespace byte.
   */
  boolean rawTextBodyRead;
  boolean rawtextEndTagPending;
  int scriptDataState = SCRIPT_DATA;
  boolean inPre;

  /** Overflow root tag id, or {@code -1}. */
  int overflowTagId = -1;
  String overflowCustomName;
  int overflowSameNameDepth;
  boolean overflowIncluded;
  String overflowOpaqueName;
  int overflowOpaqueDepth;
  String overflowRawName;
  boolean overflowRawExcludesText;

  int hiddenSinceDepth = -1;
  int filterIncludedSinceDepth = -1;
  int collapseNonSpanDepth;
  int collapseSpanDepth;

  int firstBlockParentIndex = -1;
  final List<Integer> blockParentIndices = new ArrayList<>(16);

  final StringBuilder parseTextBuffer = new StringBuilder();
  final StringBuilder entityBuffer = new StringBuilder();

  PendingStartTag pendingStart;
  Scan.PendingTagScan pendingTag;
  /** Reused result of applying a start tag, so the hot path allocates nothing. */
  final ParseOps.StartTagOutcome startTagOutcome = new ParseOps.StartTagOutcome();
  /**
   * Start tag whose name ran past a chunk boundary. The name bytes seen so far are consumed into
   * this buffer, so the stream never carries (and re-reads) the growing raw prefix.
   */
  StringBuilder pendingTagName;
  /** Tokenizer state of the dropped-tag scan, seeded from the {@code <} of the pending name. */
  Scan.PendingTagScan pendingTagNameScan;
  /**
   * End tag whose name ran past a chunk boundary: the name bytes seen so far. The tokenizer state
   * after the name is kept by the discard that starts as soon as the name ends.
   */
  StringBuilder pendingCloseTagName;
  boolean baseHrefSeen;

  Discard discard = Discard.none();
  final StringBuilder scriptTextBuffer = new StringBuilder();

  final NodeStack stack = new NodeStack(TYPICAL_NESTING_DEPTH);
  Attributes attrScratch = new Attributes();

  // === Plugin tracking ===

  boolean isolateMainFound;
  boolean isolateMainClosed;
  int isolateFirstHeaderDepth = -1;
  boolean isolateAfterFooter;

  boolean frontmatterInHead;
  String frontmatterTitle;
  final List<String[]> frontmatterMeta = new ArrayList<>();

  final List<ParsedSelectorEntry> extractionParsedSelectors = new ArrayList<>();
  final List<TrackedExtraction> extractionTracked = new ArrayList<>();
  final List<io.github.mdream4j.ExtractedElement> extractionResults = new ArrayList<>();

  final List<ParsedSelectorEntry> filterIncludeParsed = new ArrayList<>();
  final List<ParsedSelectorEntry> filterExcludeParsed = new ArrayList<>();
  long filterExcludeTags = 0L;
  boolean filterExcludeTagsPresent;
  boolean filterProcessChildren = true;

  final List<ParsedSelectorEntry> tagOverrides = new ArrayList<>();
  final int[] overrideIdx = new int[Consts.MAX_TAG_ID];

  // === Markdown output state ===

  final StringBuilder buffer = new StringBuilder(1024);
  int lastContentCacheLen;
  boolean tableRenderedTable;
  boolean tableRowOpenerPending;
  int tableCurrentRowCells;
  boolean rawHtmlMarkdown;
  int rawHtmlScannedTo;
  int lineStart;
  int lineStartScannedTo;
  int headingHashRun;
  int heldBreakBytes;
  boolean heldOutputExceeded;
  int tableHeaderCells;
  int tableColumnCap;
  boolean truncated;
  final List<Integer> tableColumnAlignments = new ArrayList<>();
  boolean lastTextNodeContainsWhitespace;
  int lastTextNodeDepth;
  int lastTextNodeIndex;
  boolean hasLastTextNode;
  boolean lastNodeIsInline;
  /** Text output: the last output was an image's text, so the next text owes it a separator. */
  boolean imageTextPending;
  /** A block boundary wrote the newlines after the last text, so a later trim keeps them. */
  boolean breakAfterLastText;
  boolean pendingInlineWhitespace;

  /**
   * That separator is a blank that opened an inline element, or one an empty pair took along and
   * gave back, so it is written on its own.
   */
  boolean pendingLeadingBlank;

  /**
   * The pending separator was trimmed from a closed inline element, written in front of a pair,
   * and given back when the pair turned out empty. It stood in the output, so only a line end
   * takes it.
   */
  boolean pendingPairSeparator;

  /**
   * A decoded blank joined the pending separator a blank that opened an inline element owes. It
   * is content, so only a line end takes it.
   */
  boolean pendingDecodedBlank;

  /** The separator at {@link #pendingSpaceEnd} was trimmed from a closed inline element. */
  boolean pendingSpaceTrimmed;

  /** Stream position after the space the current element's enter wrote for a pending separator. */
  int pendingSpaceEnd = Integer.MAX_VALUE;

  /**
   * The current element's enter wrote no space for a pending separator because its own output
   * starts with one.
   */
  boolean pendingSpaceOwned;

  /** Stream position after the last separator written on its own. */
  int separatorEnd = Integer.MAX_VALUE;

  /** The cached run follows a separator written on its own. */
  boolean cacheFollowsSeparator;

  /** Open markers a block writing nothing closed inside. */
  int silentMarkers;

  /** Each open inline element's literal {@code tagOverrides} opener end, with its depth. */
  final List<int[]> literalOpenerEnds = new ArrayList<>();

  /** Buffer bytes drained so far; a stream position is this plus a buffer index. */
  int drained;

  boolean streaming;
  final List<LinkOutputState> parentLinks = new ArrayList<>();
  LinkOutputState link = new LinkOutputState();
  final List<OpenMarker> openMarkers = new ArrayList<>();
  /** The emphasis mark an exit closed just before the next text, so text must not touch it. */
  int pendingEmphasis;
  final List<CodeSpanState> codeSpans = new ArrayList<>();

  /** Depth of the raw {@code <code>} owner whose text is code, or -1 outside one. */
  int rawCodeOwnerDepth = -1;
  final List<StreamingBreakRun> streamingBreakRuns = new ArrayList<>();
  CodeFenceState codeFence;
  /**
   * A fence was written where a parser may not read it as one: opened after text on its line, or
   * for a {@code <pre>} inside inline content. Every later fence may then be read with the
   * opposite parity, so open fences no longer prove code.
   */
  boolean fencesUnreliable;
  final List<BlockquoteFrame> blockquotes = new ArrayList<>(4);
  int blockquoteLineScannedTo;
  int blockquoteLineEnd;
  final List<String> headingSlugs = new ArrayList<>();
  final List<FragmentLink> fragmentLinks = new ArrayList<>();
  boolean inHeading;
  int headingBufferStart;

  final StringBuilder listIndent = new StringBuilder();
  final List<Integer> listIndentWidths = new ArrayList<>(8);
  final List<Integer> orderedStarts = new ArrayList<>();
  final List<Integer> listItemCounts = new ArrayList<>();

  /** Marker characters of each open {@code <ul>}/{@code <ol>}, innermost last. */
  final List<ListMarker> listMarkers = new ArrayList<>(8);

  /**
   * Last marker character of the list that last closed with items, or 0 once visible output
   * leaving the buffer, or the close of a quote around it, ends its run.
   */
  int siblingListMarker;

  /** {@code <li>} depth that list closed at: a list opening at another one is no sibling. */
  int siblingListDepth;

  /** Quote frames open around that list. */
  int siblingListQuotes;

  /** Buffer offset where output after that list may turn visible. */
  int listGapFrom;

  /** The latest item marker is {@code *}, where a rule on its line reads {@code * ***}. */
  boolean lastItemStar;

  /** Marker characters of an open list. */
  static final class ListMarker {
    /** Character the built-in enter of its items writes. */
    int selected;

    /** Character the latest marker in the list actually used, or 0 before an item wrote one. */
    int written;

    ListMarker(int selected) {
      this.selected = selected;
    }
  }

  boolean preFencePending;
  int preFencePendingDepth;
  String preFenceLang = "";
  int preFenceOwnerDepth;
  boolean emptyItemHazard;
  int emptyItemLineStart;
  int emptyItemLen;
  boolean emptyItemAfterCr;
  /**
   * A drain found content on the marker's line, so nothing will be inserted there and the line may
   * be freed; the guard itself stays armed.
   */
  boolean emptyItemAnswered;
  boolean listRulePending;
  /**
   * A heading closed in a list item. Inside the item its block spacing is collapsed, so the next
   * visible content owes it the block break the root writes, or that content joins the heading's
   * line.
   */
  boolean headingBreakPending;

  /**
   * The space run ending the line a dropped caption hands its heading break back to, with the
   * start of that run and whether the line opens a block. Empty captions in a row check the same
   * line, so it is read once rather than at every exit.
   */
  int captionLineSpacesEnd = -1;
  int captionLineSpacesStart;
  int captionLineOpensStart = -1;
  boolean captionLineOpens;

  int hardBreakEnd = -1;
  int captionBoundary;
  int captionBoundaryNewLines;
  final List<CaptionFrame> captionFrames = new ArrayList<>(2);
  final List<HtmlFrame> htmlFrames = new ArrayList<>(4);

  int lastYieldedLength;
  /**
   * The emphasis closers that end the output, one right after the other, as {@code [start, end]}.
   * An opener of the same delimiter written next would touch its closer, which CommonMark reads as
   * one run, so the pair is reopened.
   */
  final List<int[]> closedMarkers = new ArrayList<>(2);
  boolean hasStreamedOutput;
  /**
   * Whether a drain has removed output. One that cut only document-leading whitespace, which the
   * start trim never yields, leaves the buffer at the output start still.
   */
  boolean drainedContent;
  final char[] flushedTail = {'\n', '\n'};
  int bufferStartColumn;
  boolean preserveLeadingWhitespace;

  /** How the line a drain cut leads with, so the remaining fragment can still classify it. */
  static final int CUT_LEAD_UNCUT = 0;
  static final int CUT_LEAD_BLANK = 1;
  static final int CUT_LEAD_RAW_HTML = 2;
  static final int CUT_LEAD_ROW = 3;
  static final int CUT_LEAD_CONTENT = 4;
  static final int RAW_HTML_MAX_INDENT = 3;

  int cutLineLeadKind = CUT_LEAD_UNCUT;
  int cutLineLeadIndent;
  /** Test switch: skip draining so on/off outputs can be compared. */
  boolean disableDrain;
  /** Test switch: skip the plain-text fast paths so on/off outputs can be compared. */
  boolean fastPaths = true;

  boolean retainsWholeDocument() {
    return (cleanFlags & CLEAN_FRAGMENTS) != 0;
  }

  /**
   * Whether output has left the buffer front, so {@link #flushedTail} describes the bytes
   * immediately before {@code buffer[0]}.
   *
   * <p>Yielding alone is no evidence: until a drain actually cuts, the tail still holds its
   * document-start sentinel, and reading it invents a newline that cancels a real block separator.
   */
  boolean hasFlushedTail() {
    return cutLineLeadKind != CUT_LEAD_UNCUT;
  }

  int cleanFlags;
  final boolean cleanUrls;

  // === Constants ===

  static final int TYPICAL_NESTING_DEPTH = 32;
  static final int TEXT_RUN_FLUSH_THRESHOLD = 64 * 1024;
  /** How much a run grows between scans for a usable word boundary. */
  static final int TEXT_RUN_SPLIT_SCAN = 64;
  /** GFM has no {@code colspan}; a wider cell is capped to this many columns. */
  static final int MAX_CELL_SPAN = 64;

  static final int NO_OVERRIDE = 255;

  static final int CLEAN_EMPTY_LINKS = 1;
  static final int CLEAN_FRAGMENTS = 2;
  static final int CLEAN_REDUNDANT_LINKS = 4;
  static final int CLEAN_SELF_LINK_HEADINGS = 8;
  static final int CLEAN_EMPTY_IMAGES = 16;
  static final int CLEAN_EMPTY_LINK_TEXT = 32;

  static final int SCRIPT_DATA = 0;
  static final int SCRIPT_DATA_ESCAPED = 1;
  static final int SCRIPT_DATA_ESCAPED_DASH = 2;
  static final int SCRIPT_DATA_ESCAPED_DASH_DASH = 3;
  static final int SCRIPT_DATA_DOUBLE_ESCAPED = 4;
  static final int SCRIPT_DATA_DOUBLE_ESCAPED_DASH = 5;
  static final int SCRIPT_DATA_DOUBLE_ESCAPED_DASH_DASH = 6;
  static final int GFM_HAZARD_BIT = 1;
  static final int GFM_NEWLINE_BIT = 2;
  static final int GFM_TEXT_ACTIVE_BIT = 4;

  static final int MAX_ORDERED_START = 999_999_999;

  /** Per-byte GFM flags shared by the parser and escaping pass. */
  static final int[] GFM_BYTE_FLAGS = buildGfmByteFlags();

  /** Bytes the parser may batch without inspecting their escaping. */
  static final boolean[] BATCHABLE_TEXT = buildBatchableText();

  ConvertState(Options options, int capacity) {
    this.options = options;
    this.origin = options.origin();
    this.format = options.format();
    this.plainText = format == OutputFormat.TEXT;
    this.htmlFormat = format == OutputFormat.HTML;
    this.wrapWidth = options.wrapWidth();
    this.maxNodeBytes = options.maxNodeBytes();
    this.maxNodeBytesInt =
        maxNodeBytes == 0 ? 0 : (int) Math.min(maxNodeBytes, Integer.MAX_VALUE);
    this.tableColumnCap =
        maxNodeBytes == 0
            ? Integer.MAX_VALUE
            : (int) Math.max(1, Math.min(maxNodeBytes / 7, Integer.MAX_VALUE));

    for (int i = 0; i < overrideIdx.length; i++) {
      overrideIdx[i] = NO_OVERRIDE;
    }

    Clean clean = options.clean();
    boolean urls = false;
    if (clean != null) {
      urls = clean.urls();
      if (clean.emptyLinks()) {
        cleanFlags |= CLEAN_EMPTY_LINKS;
      }
      if (clean.fragments()) {
        cleanFlags |= CLEAN_FRAGMENTS;
      }
      if (clean.redundantLinks()) {
        cleanFlags |= CLEAN_REDUNDANT_LINKS;
      }
      if (clean.selfLinkHeadings()) {
        cleanFlags |= CLEAN_SELF_LINK_HEADINGS;
      }
      if (clean.emptyImages()) {
        cleanFlags |= CLEAN_EMPTY_IMAGES;
      }
      if (clean.emptyLinkText()) {
        cleanFlags |= CLEAN_EMPTY_LINK_TEXT;
      }
    }
    this.cleanUrls = urls;

    Plugins plugins = options.plugins();
    boolean hasTailwind = false;
    boolean hasIsolate = false;
    boolean hasFrontmatter = false;
    boolean hasFilter = false;
    boolean hasExtraction = false;
    boolean hasOverrides = false;
    boolean pluginsPresent = plugins != null;

    if (plugins != null) {
      hasTailwind = plugins.tailwindEnabled();
      hasIsolate = plugins.isolateMainEnabled();
      hasFrontmatter = plugins.frontmatter() != null;
      Filter filter = plugins.filter();
      if (filter != null) {
        hasFilter = true;
        for (String selector : filter.include()) {
          filterIncludeParsed.add(
              new ParsedSelectorEntry(selector, Selector.parseSelectorList(selector)));
        }
        for (String selector : filter.exclude()) {
          filterExcludeParsed.add(
              new ParsedSelectorEntry(selector, Selector.parseSelectorList(selector)));
        }
        Long excludeTagMask = excludeTagTable(filterExcludeParsed);
        this.filterExcludeTagsPresent = excludeTagMask != null;
        this.filterExcludeTags = excludeTagMask == null ? 0L : excludeTagMask;
        this.filterProcessChildren = filter.processChildren();
      }
      if (plugins.extraction() != null) {
        hasExtraction = true;
        for (String selector : plugins.extraction().selectors()) {
          extractionParsedSelectors.add(
              new ParsedSelectorEntry(selector, Selector.parseSelectorList(selector)));
        }
      }
      Map<String, TagOverride> overrides = plugins.tagOverrides();
      if (!overrides.isEmpty()) {
        hasOverrides = true;
        int index = 0;
        for (Map.Entry<String, TagOverride> entry : overrides.entrySet()) {
          TagOverride config = entry.getValue();
          int aliasTagId = -1;
          if (config.alias() != null) {
            Integer id = Consts.get_tag_id(config.alias());
            aliasTagId = id == null ? -1 : id;
          }
          tagOverrides.add(new ParsedSelectorEntry(entry.getKey(), config, aliasTagId));
          Integer id = Consts.get_tag_id(entry.getKey());
          if (id != null && overrideIdx[id] == NO_OVERRIDE && index < NO_OVERRIDE) {
            overrideIdx[id] = index;
          }
          index++;
        }
      }
    }

    this.hasPlugins = pluginsPresent;
    this.hasTailwind = hasTailwind;
    this.hasIsolateMain = hasIsolate;
    this.hasFrontmatter = hasFrontmatter;
    this.hasFilter = hasFilter;
    this.hasExtraction = hasExtraction;
    this.hasTagOverrides = hasOverrides;
    this.attrsForceAll = hasFilter || hasExtraction || (hasTailwind && maxNodeBytes != 0);
  }

  // === Small helpers shared with the ported modules ===

  boolean isMarkdown() {
    return format == OutputFormat.MARKDOWN;
  }

  boolean isHtml() {
    return format == OutputFormat.HTML;
  }

  boolean inTableCell() {
    return depthMap[Consts.TAG_TD] > 0 || depthMap[Consts.TAG_TH] > 0;
  }

  /** Whether the open link's {@code [} ends the output, so text written now leads its label. */
  boolean leadsLinkLabel() {
    return link.open && link.bracketEmitted && link.bracketPos + 1 == buffer.length();
  }

  boolean inHeading() {
    return depthMap[Consts.TAG_H1] > 0
        || depthMap[Consts.TAG_H2] > 0
        || depthMap[Consts.TAG_H3] > 0
        || depthMap[Consts.TAG_H4] > 0
        || depthMap[Consts.TAG_H5] > 0
        || depthMap[Consts.TAG_H6] > 0;
  }

  boolean inRawHtmlBlock() {
    return rawHtmlBlockOpen;
  }

  /** Fast paths are on; tests can turn them off so both paths can be compared. */
  boolean fastPathsEnabled() {
    return fastPaths;
  }

  int rawHtmlBlockDepth() {
    return depthMap[Consts.TAG_DETAILS]
        + depthMap[Consts.TAG_SUMMARY]
        + depthMap[Consts.TAG_ADDRESS]
        + depthMap[Consts.TAG_DL]
        + depthMap[Consts.TAG_DT]
        + depthMap[Consts.TAG_DD];
  }

  static boolean isRawHtmlBlockTag(int id) {
    return id == Consts.TAG_DETAILS
        || id == Consts.TAG_SUMMARY
        || id == Consts.TAG_ADDRESS
        || id == Consts.TAG_DL
        || id == Consts.TAG_DT
        || id == Consts.TAG_DD;
  }

  void refreshRawHtmlBlock(int id) {
    if (isRawHtmlBlockTag(id)) {
      rawHtmlBlockOpen = rawHtmlBlockDepth() > 0;
    }
  }

  int attrMask(TagHandler handler) {
    int bits = attrsForceAll ? Consts.ATTR_ALL : handler == null ? Consts.ATTR_NONE : handler.wantedAttrs;
    return bits | (hasTailwind ? Consts.ATTR_CLASS : Consts.ATTR_NONE);
  }

  int parserTagDepth(int tagId) {
    return depthMap[tagId] + (overflowTagId == tagId ? 1 : 0);
  }

  int parserLastTagId() {
    if (overflowTagId >= 0) {
      return overflowTagId;
    }
    ElementNode last = stack.size() == 0 ? null : stack.get(stack.size() - 1);
    return last == null ? -1 : last.tagId;
  }

  void popParserTop() {
    if (overflowSameNameDepth > 0) {
      clearOverflow();
    } else {
      ParseOps.closeNode(this);
    }
  }

  void clearOverflow() {
    overflowTagId = -1;
    overflowCustomName = null;
    overflowSameNameDepth = 0;
    overflowIncluded = false;
    overflowRawName = null;
    overflowRawExcludesText = false;
  }

  void clearOpaqueOverflow() {
    overflowOpaqueName = null;
    overflowOpaqueDepth = 0;
  }

  boolean matchesOverflowTag(String tagName, int tagId, boolean isBuiltin) {
    if (isBuiltin) {
      return overflowTagId == tagId;
    }
    return overflowCustomName != null && overflowCustomName.equals(tagName);
  }

  boolean matchesOpaqueTag(String tagName) {
    return overflowOpaqueName != null && Chars.asciiEqualsIgnoreCase(overflowOpaqueName, tagName);
  }

  void updateInPreOnClose(int id) {
    if (id == Consts.TAG_PRE && depthMap[Consts.TAG_PRE] == 0) {
      inPre = false;
    }
  }

  TagOverride overrideForId(int id) {
    int index = overrideIdx[id];
    if (index == NO_OVERRIDE || index >= tagOverrides.size()) {
      return null;
    }
    return tagOverrides.get(index).override;
  }

  TagOverride overrideForNode(ElementNode node) {
    if (!hasTagOverrides) {
      return null;
    }
    if (node.tagId >= 0 && node.customName() == null) {
      return overrideForId(node.tagId);
    }
    for (ParsedSelectorEntry entry : tagOverrides) {
      if (entry.selector.equals(node.name())) {
        return entry.override;
      }
    }
    return null;
  }

  TagOverride overrideForName(String name, int builtinTagId) {
    if (builtinTagId >= 0) {
      return overrideForId(builtinTagId);
    }
    for (ParsedSelectorEntry entry : tagOverrides) {
      if (entry.selector.equals(name)) {
        return entry.override;
      }
    }
    return null;
  }

  int aliasTagId(String tagName, int builtinTagId) {
    TagOverride config = overrideForName(tagName, builtinTagId);
    return config == null ? -1 : aliasId(config);
  }

  int aliasId(TagOverride config) {
    if (config == null || config.alias() == null) {
      return -1;
    }
    Integer id = Consts.get_tag_id(config.alias());
    return id == null ? -1 : id;
  }

  int orderedItemNumber(int index) {
    int start = 1;
    if (!orderedStarts.isEmpty()) {
      Integer value = orderedStarts.get(orderedStarts.size() - 1);
      if (value != null) {
        start = value;
      }
    }
    long number = (long) start + index;
    return (int) Math.min(number, MAX_ORDERED_START);
  }

  /**
   * Every bare tag selector as a bitmask, or {@code null} when one is not a tag name.
   *
   * <p>The caller may then skip selector matching for built-in tags. An unknown bare tag name
   * still counts as a tag selector (it can only match a custom element), so it only leaves its bit
   * clear. Tag ids beyond the mask force the general path rather than truncating it.
   */
  private static Long excludeTagTable(List<ParsedSelectorEntry> selectors) {
    long table = 0L;
    for (ParsedSelectorEntry entry : selectors) {
      ParsedSelector parsed = entry.parsed;
      if (parsed.kind != ParsedSelector.Kind.TAG) {
        return null;
      }
      Integer id = Consts.get_tag_id(parsed.text);
      if (id == null) {
        continue;
      }
      if (id >= 64) {
        return null;
      }
      table |= 1L << id;
    }
    return table;
  }

  private static int[] buildGfmByteFlags() {
    int[] table = new int[256];
    long low = (1L << '*') | (1L << '<') | (1L << '&');
    long high =
        (1L << ('[' - 64))
            | (1L << ('\\' - 64))
            | (1L << ('_' - 64))
            | (1L << ('`' - 64))
            | (1L << ('~' - 64));
    for (int c = 33; c < 0x80; c++) {
      long mask = c < 64 ? low : high;
      if (((mask >>> (c & 63)) & 1L) != 0) {
        table[c] |= GFM_HAZARD_BIT;
      }
    }
    table['\n'] |= GFM_NEWLINE_BIT;
    table['\r'] |= GFM_NEWLINE_BIT;
    String active = "\\*_~`[]|><&\n\r#-+=.) 0123456789";
    for (int i = 0; i < active.length(); i++) {
      table[active.charAt(i)] |= GFM_TEXT_ACTIVE_BIT;
    }
    return table;
  }

  private static boolean[] buildBatchableText() {
    boolean[] table = new boolean[256];
    long low = (1L << '*') | (1L << '<');
    long high =
        (1L << ('[' - 64))
            | (1L << ('\\' - 64))
            | (1L << ('_' - 64))
            | (1L << ('`' - 64))
            | (1L << ('~' - 64));
    for (int c = 33; c < 0x80; c++) {
      long mask = c < 64 ? low : high;
      table[c] = ((mask >>> (c & 63)) & 1L) == 0;
    }
    table['&'] = false;
    return table;
  }

  // === Nested state types ===

  static final class ParsedSelectorEntry {
    final String selector;
    final ParsedSelector parsed;
    final TagOverride override;
    final int aliasTagId;

    ParsedSelectorEntry(String selector, ParsedSelector parsed) {
      this.selector = selector;
      this.parsed = parsed;
      this.override = null;
      this.aliasTagId = -1;
    }

    ParsedSelectorEntry(String selector, TagOverride override, int aliasTagId) {
      this.selector = selector;
      this.parsed = null;
      this.override = override;
      this.aliasTagId = aliasTagId;
    }
  }

  static final class TrackedExtraction {
    final String selector;
    final int stackDepth;
    final StringBuilder textContent = new StringBuilder();
    final String tagName;
    final List<String[]> attributes;

    TrackedExtraction(
        String selector, int stackDepth, String tagName, List<String[]> attributes) {
      this.selector = selector;
      this.stackDepth = stackDepth;
      this.tagName = tagName;
      this.attributes = attributes;
    }
  }

  static final class LinkOutputState {
    int bracketPos;
    boolean skipped;
    boolean rawHtmlOpen;
    int urlMaxLen;
    boolean holdForever;
    boolean pinsOutput;
    boolean holdReleased;
    boolean emptyTextPending;
    boolean bracketEmitted;
    boolean rewritesBracket;
    boolean open;
    int beginDepth;
    boolean startsAtHardBreak;
    /**
     * The pending emphasis closers this link's {@code [} and its close cancelled. The opener is
     * recorded for cleaners that unwrap links; the close only for {@code clean.fragments}, which
     * may remove both again.
     */
    int closerBefore;
    int closerAfter;
    /** Bytes before the link bracket owned by a pending heading break. */
    int headingBreakPrefixLen;

    void reset() {
      bracketPos = 0;
      skipped = false;
      rawHtmlOpen = false;
      urlMaxLen = 0;
      holdForever = false;
      pinsOutput = false;
      holdReleased = false;
      emptyTextPending = false;
      bracketEmitted = false;
      rewritesBracket = false;
      open = false;
      beginDepth = 0;
      startsAtHardBreak = false;
      closerBefore = 0;
      closerAfter = 0;
      headingBreakPrefixLen = 0;
    }

    void copyFrom(LinkOutputState other) {
      bracketPos = other.bracketPos;
      skipped = other.skipped;
      rawHtmlOpen = other.rawHtmlOpen;
      urlMaxLen = other.urlMaxLen;
      holdForever = other.holdForever;
      pinsOutput = other.pinsOutput;
      holdReleased = other.holdReleased;
      emptyTextPending = other.emptyTextPending;
      bracketEmitted = other.bracketEmitted;
      rewritesBracket = other.rewritesBracket;
      open = other.open;
      beginDepth = other.beginDepth;
      startsAtHardBreak = other.startsAtHardBreak;
      closerBefore = other.closerBefore;
      closerAfter = other.closerAfter;
      headingBreakPrefixLen = other.headingBreakPrefixLen;
    }
  }

  static final class OpenMarker {
    int outputStart;
    int contentStart;
    int kind;
    boolean startsAtHardBreak;
    /** The pending closer this opener cleared, back in force if the pair drops. */
    int pending;
    boolean restoresHeadingBreak;
    /** A word separator sits right before the opener, moved there or written for a pending one. */
    boolean followsSeparator;
    /** That separator was trimmed from a closed inline element. */
    boolean separatorTrimmed;
    /** Openers in the contiguous emphasis run this one ends, itself included. */
    int runLen = 1;
    /**
     * The delimiter length if the pair continues the one before it. Its opener would have touched
     * that closer, so neither was written and the pair cannot be dropped as empty. Zero otherwise.
     */
    int reopened;
    /**
     * The delimiter length if the reopened pair was written out again because a pair of its own
     * delimiter opened right inside it.
     */
    int unmerged;
    /** An entity-decoded blank is all this code-like span holds so far. */
    boolean decodedBlank;
    /** A span around this one holds such a blank. */
    boolean blankOutside;
    /**
     * Where vertical-tab-only text first kept it open ({@code -1} if never); charged to the cap.
     */
    int verticalTabStart = -1;
  }

  static final class CodeSpanState {
    int depth;
    int outputStart;
    int contentStart;
    boolean openerEmitted;
    boolean exhausted;
  }

  static final class CodeFenceState {
    int outputStart;
    int markerOffset;
    int contentStart;
    String indent;
    String language;
  }

  /**
   * A run of identical whitespace fragments a streaming {@code <br>} wrote once and counted, so a
   * long run costs one copy until it is expanded on the way out.
   */
  static final class StreamingBreakRun {
    int outputStart;
    int outputEnd;
    String unit;
    int count;
  }

  static final class BlockquoteFrame {
    int contentStart;
    int itemSeparatorLen;
    final String listIndent;

    BlockquoteFrame(int contentStart, String listIndent) {
      this.contentStart = contentStart;
      this.listIndent = listIndent;
    }
  }

  static final int CAPTION_PENDING = 0;
  static final int CAPTION_TENTATIVE = 1;
  static final int CAPTION_COMMITTED = 2;

  static final int CAPTION_BOUNDARY_NONE = 0;
  static final int CAPTION_BOUNDARY_PENDING = 1;
  static final int CAPTION_BOUNDARY_CONSUME_SPACE = 2;
  static final int CAPTION_BOUNDARY_QUOTE_PARENT = 3;
  static final int CAPTION_BOUNDARY_QUOTE_TENTATIVE = 4;
  /** {@code CAPTION_BOUNDARY_QUOTE_TENTATIVE} past a closing delimiter. */
  static final int QUOTE_CLOSED = Integer.MAX_VALUE;

  static final class CaptionFrame {
    int state = CAPTION_PENDING;
    int[] spacing = {0, 0};
    DeferredBreakRun deferredBreaks;
    boolean hasInternalBreak;
    /**
     * The caption took a pending heading break at its enter. Dropped empty, it writes no separation
     * of its own, so its exit owes the break again.
     */
    boolean restoresHeadingBreak;

    int tentativeOutputStart;
    int tentativeContentStart;
    boolean tentativeRestoreSpace;
    boolean tentativeRestorePendingWhitespace;
  }

  static final class DeferredBreakRun {
    String fragment;
    int count;
  }

  static final int HTML_FRAME_HEADING = 0;
  static final int HTML_FRAME_PRE = 1;

  /** A heading or preformatted block buffered separately from the main output. */
  static final class HtmlFrame {
    final int kind;
    int level;
    int depth;
    String language = "";
    boolean languagePending;
    final StringBuilder output = new StringBuilder();
    final StringBuilder text = new StringBuilder();

    HtmlFrame(int kind) {
      this.kind = kind;
    }
  }

  static final class FragmentLink {
    int bracketStart;
    int textEnd;
    int linkEnd;
    final String fragment;
    final boolean hasTitle;
    /**
     * Pending emphasis closers cancelled by the {@code [} and by the {@code ](} close. When a
     * broken link loses its wrappers, the closer is adjacent to the next byte again and needs the
     * same numeric reference as without the link.
     */
    final int bracketCloser;
    final int textCloser;

    FragmentLink(
        int bracketStart,
        int textEnd,
        int linkEnd,
        String fragment,
        boolean hasTitle,
        int bracketCloser,
        int textCloser) {
      this.bracketStart = bracketStart;
      this.textEnd = textEnd;
      this.linkEnd = linkEnd;
      this.fragment = fragment;
      this.hasTitle = hasTitle;
      this.bracketCloser = bracketCloser;
      this.textCloser = textCloser;
    }
  }

  static final class PendingStartTag {
    final String customName;
    final int tagId;
    final boolean isBuiltin;
    /** Fixed for the whole tag, so it is decided once when the scan parks. */
    final boolean selfClosing;
    final Scan.TagCarry carry;
    Attributes attrs;

    PendingStartTag(
        String customName,
        int tagId,
        boolean isBuiltin,
        boolean selfClosing,
        Scan.TagCarry carry,
        Attributes attrs) {
      this.customName = customName;
      this.tagId = tagId;
      this.isBuiltin = isBuiltin;
      this.selfClosing = selfClosing;
      this.carry = carry;
      this.attrs = attrs;
    }

    String name() {
      if (customName != null) {
        return customName;
      }
      return tagId >= 0 ? Consts.TAG_NAMES[tagId] : "";
    }
  }

  /** Scanner bookkeeping for a token being dropped because it outgrew the cap. */
  static final class Discard {
    static final int KIND_NONE = 0;
    static final int KIND_TAG = 1;
    static final int KIND_COMMENT = 2;
    static final int KIND_CLOSETAG = 3;
    static final int KIND_DOCTYPE = 4;
    static final int KIND_CDATA = 5;

    final int kind;
    final Scan.PendingTagScan tag;
    final Scan.DiscardedComment comment;
    final Scan.DiscardedCloseTag closeTag;
    final int[] brackets;

    private Discard(
        int kind,
        Scan.PendingTagScan tag,
        Scan.DiscardedComment comment,
        Scan.DiscardedCloseTag closeTag,
        int[] brackets) {
      this.kind = kind;
      this.tag = tag;
      this.comment = comment;
      this.closeTag = closeTag;
      this.brackets = brackets;
    }

    static Discard none() {
      return new Discard(KIND_NONE, null, null, null, null);
    }

    static Discard tag(Scan.PendingTagScan pending) {
      return new Discard(KIND_TAG, pending, null, null, null);
    }

    static Discard comment(Scan.DiscardedComment state) {
      return new Discard(KIND_COMMENT, null, state, null, null);
    }

    static Discard closeTag(Scan.DiscardedCloseTag state) {
      return new Discard(KIND_CLOSETAG, null, null, state, null);
    }

    static Discard doctype() {
      return new Discard(KIND_DOCTYPE, null, null, null, null);
    }

    static Discard cdata(int brackets) {
      return new Discard(KIND_CDATA, null, null, null, new int[] {brackets});
    }
  }
}
