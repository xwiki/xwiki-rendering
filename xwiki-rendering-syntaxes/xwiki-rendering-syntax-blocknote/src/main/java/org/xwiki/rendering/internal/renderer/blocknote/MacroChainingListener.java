/*
 * See the NOTICE file distributed with this work for additional
 * information regarding copyright ownership.
 *
 * This is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation; either version 2.1 of
 * the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with this software; if not, write to the Free
 * Software Foundation, Inc., 51 Franklin St, Fifth Floor, Boston, MA
 * 02110-1301 USA, or see the FSF site: http://www.fsf.org.
 */
package org.xwiki.rendering.internal.renderer.blocknote;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.apache.commons.lang3.exception.ExceptionUtils;
import org.slf4j.Logger;
import org.xwiki.component.manager.ComponentLookupException;
import org.xwiki.component.manager.ComponentManager;
import org.xwiki.rendering.blocknote.BlockNoteMacroConverter;
import org.xwiki.rendering.internal.parser.blocknote.blocks.AbstractBlockParser;
import org.xwiki.rendering.listener.MetaData;
import org.xwiki.rendering.listener.chaining.AbstractChainingListener;
import org.xwiki.rendering.listener.chaining.ListenerChain;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import static org.xwiki.rendering.internal.parser.blocknote.blocks.AbstractBlockParser.CHILDREN;
import static org.xwiki.rendering.internal.parser.blocknote.blocks.AbstractBlockParser.CONTENT;
import static org.xwiki.rendering.internal.parser.blocknote.blocks.AbstractBlockParser.PROPS;
import static org.xwiki.rendering.internal.parser.blocknote.blocks.AbstractBlockParser.TYPE;
import static org.xwiki.rendering.internal.parser.blocknote.blocks.AbstractEmbedBlockParser.EMBED_MACRO_PREFIX;
import static org.xwiki.rendering.internal.parser.blocknote.blocks.AbstractMacroBlockParser.CALL;
import static org.xwiki.rendering.internal.parser.blocknote.blocks.AbstractMacroBlockParser.NAME;
import static org.xwiki.rendering.internal.parser.blocknote.blocks.AbstractMacroBlockParser.PARAMETERS;
import static org.xwiki.rendering.internal.parser.blocknote.blocks.ImageBlockParser.CAPTION;
import static org.xwiki.rendering.internal.parser.blocknote.blocks.ImageBlockParser.PREVIEW_WIDTH;
import static org.xwiki.rendering.internal.parser.blocknote.blocks.ImageBlockParser.URL;
import static org.xwiki.rendering.internal.parser.blocknote.blocks.InlineMacroBlockParser.INLINE_MACRO;
import static org.xwiki.rendering.internal.parser.blocknote.blocks.MacroBlockParser.MACRO;

/**
 * Renders macros to BlockNote JSON format.
 *
 * @version $Id$
 * @since 18.6.0RC1
 */
public class MacroChainingListener extends AbstractChainingListener
{
    /**
     * The type representing a list of blocks.
     */
    private static final String BLOCK_LIST = "java.util.List<org.xwiki.rendering.block.Block>";

    private static final String SHOW_PREVIEW = "showPreview";

    private final Context context;

    private final ComponentManager componentManager;

    private final Logger logger;

    /**
     * Creates a new instance using the provided listener chain.
     * 
     * @param listenerChain the listener chain
     * @param componentManager the component manager used to look up the macro converters
     * @param logger the logger used to report macro conversion failures
     */
    public MacroChainingListener(ListenerChain listenerChain, ComponentManager componentManager, Logger logger)
    {
        setListenerChain(listenerChain);
        this.context = new Context(listenerChain);
        this.componentManager = componentManager;
        this.logger = logger;
    }

    @Override
    public void onMacro(String id, Map<String, String> parameters, String content, boolean inline)
    {
        // Treat macros that have not been executed as macros without output.
        beginMacroMarker(id, parameters, content, inline);
        endMacroMarker(id, parameters, content, inline);
    }

    @Override
    public void beginMacroMarker(String id, Map<String, String> parameters, String content, boolean inline)
    {
        if (this.context.getTextState().isPlainTextRendering()) {
            this.context.getTextState().addText(content, inline);
        } else if (id.startsWith(EMBED_MACRO_PREFIX)) {
            beginEmbedBlock(id.substring(EMBED_MACRO_PREFIX.length()), inline);
        } else {
            // The macro parameters are not block parameters: they are passed unchanged in the macro call. In
            // particular, a macro parameter named "style" is not necessarily CSS (e.g. the mention macro's display
            // style), so we must not map it to block properties.
            ObjectNode macro = this.context.getBlockNoteState().beginBlock(inline ? INLINE_MACRO : MACRO, false,
                false, false, !inline);
            ObjectNode macroProperties = macro.putObject(PROPS);
            macroProperties.set(CALL, getMacroCall(id, parameters, content));
            ArrayNode output = this.context.getBlockNoteState().getObjectMapper().createArrayNode();
            macroProperties.set("output", output);
            this.context.getBlockNoteState().getBlockNotePath().push(output);
        }
    }

    private void beginEmbedBlock(String type, boolean inline)
    {
        ObjectNode embed = this.context.getBlockNoteState().beginBlock(type, true, false, false, !inline);
        ObjectNode embedProperties = (ObjectNode) embed.path(PROPS);
        ObjectNode unknownParameters = (ObjectNode) embedProperties.remove(AbstractBlockParser.PARAMETERS);
        if (unknownParameters.path(NAME).isTextual()) {
            embedProperties.put(NAME, unknownParameters.remove(NAME).asText());
        }
        if (unknownParameters.path(URL).isTextual()) {
            embedProperties.put(URL, unknownParameters.remove(URL).asText());
        }
        if (unknownParameters.path(CAPTION).isTextual()) {
            embedProperties.put(CAPTION, unknownParameters.remove(CAPTION).asText());
        }
        if (unknownParameters.path(SHOW_PREVIEW).isValueNode()) {
            embedProperties.put(SHOW_PREVIEW, unknownParameters.remove(SHOW_PREVIEW).asBoolean());
        }
        if (unknownParameters.path(PREVIEW_WIDTH).isValueNode()) {
            embedProperties.put(PREVIEW_WIDTH, unknownParameters.remove(PREVIEW_WIDTH).asInt());
        }
    }

    private ObjectNode getMacroCall(String id, Map<String, String> parameters, String content)
    {
        ObjectNode macroParams = this.context.getBlockNoteState().getObjectMapper().createObjectNode();
        for (Map.Entry<String, String> entry : parameters.entrySet()) {
            macroParams.put(entry.getKey(), entry.getValue());
        }

        ObjectNode macroCall = this.context.getBlockNoteState().getObjectMapper().createObjectNode();
        macroCall.put(NAME, id);
        macroCall.set(PARAMETERS, macroParams);
        if (content != null) {
            macroCall.put(CONTENT, content);
        }

        return macroCall;
    }

    @Override
    public void endMacroMarker(String name, Map<String, String> parameters, String content, boolean isInline)
    {
        JsonNode macroBlock = this.context.getBlockNoteState().endBlock();
        if (macroBlock instanceof ObjectNode macroBlockObject && isMacroBlock(macroBlockObject)) {
            maybeConvertMacroBlock(name, macroBlockObject);
        }
    }

    private boolean isMacroBlock(ObjectNode block)
    {
        String type = block.path(TYPE).asText();
        return MACRO.equals(type) || INLINE_MACRO.equals(type);
    }

    /**
     * Replaces the given macro block with the dedicated BlockNote block provided by the converter associated with the
     * given macro, if any.
     *
     * @param macroId the macro identifier
     * @param macroBlock the macro block to convert
     */
    private void maybeConvertMacroBlock(String macroId, ObjectNode macroBlock)
    {
        Optional<ObjectNode> block = Optional.empty();
        if (this.componentManager != null
            && this.componentManager.hasComponent(BlockNoteMacroConverter.class, macroId)) {
            try {
                block = this.componentManager.<BlockNoteMacroConverter>getInstance(BlockNoteMacroConverter.class,
                    macroId).toBlock(macroBlock);
            } catch (ComponentLookupException e) {
                this.logger.warn("Failed to look up the BlockNote converter for macro [{}]. Root cause is [{}].",
                    macroId, ExceptionUtils.getRootCauseMessage(e));
            }
        }
        if (block.isPresent()) {
            JsonNode parent = this.context.getBlockNoteState().getBlockNotePath().peek();
            if (parent instanceof ArrayNode siblings) {
                for (int i = 0; i < siblings.size(); i++) {
                    if (siblings.get(i) == macroBlock) {
                        siblings.set(i, block.get());
                        break;
                    }
                }
            }
        }
    }

    @Override
    public void beginMetaData(MetaData metadata)
    {
        if (!this.context.getTextState().isPlainTextRendering() && metadata.contains(MetaData.NON_GENERATED_CONTENT)) {
            ObjectNode macroBlock = getMacroBlock();
            if (macroBlock == null) {
                throw new IllegalStateException("Unexpected non-generated content outside macro markers.");
            }
            ObjectNode editableArea =
                this.context.getBlockNoteState().beginBlock("xwikiEditable", false, false, true, true);
            if (metadata.contains(MetaData.PARAMETER_NAME)) {
                editableArea.put("name", (String) metadata.getMetaData(MetaData.PARAMETER_NAME));
            }
            if (!BLOCK_LIST.equals(metadata.getMetaData(MetaData.NON_GENERATED_CONTENT))) {
                this.context.getTextState().beginPlainTextRendering();
            }
        }
    }

    @Override
    public void endMetaData(MetaData metadata)
    {
        if (!this.context.getTextState().isPlainTextRendering() && metadata.contains(MetaData.NON_GENERATED_CONTENT)) {
            ObjectNode editableArea = (ObjectNode) this.context.getBlockNoteState().endBlock();

            Object value = editableArea.remove(CHILDREN);
            if (!BLOCK_LIST.equals(metadata.getMetaData(MetaData.NON_GENERATED_CONTENT))) {
                value = this.context.getTextState().endPlainTextRendering();
            }

            ObjectNode macroBlock = getMacroBlock();
            if (metadata.contains(MetaData.PARAMETER_NAME)) {
                // Inplace editable macro parameter.
                String parameterName = (String) metadata.getMetaData(MetaData.PARAMETER_NAME);
                setMacroParameter(macroBlock, parameterName, value);
            } else {
                // Inplace editable macro content.
                setMacroContent(macroBlock, value);
            }
        }
    }

    private ObjectNode getMacroBlock()
    {
        for (JsonNode node : this.context.getBlockNoteState().getBlockNotePath()) {
            String type = node.path(TYPE).asText();
            if (List.of(MACRO, INLINE_MACRO).contains(type)) {
                return (ObjectNode) node;
            }
        }
        return null;
    }

    private void setMacroParameter(ObjectNode macroBlock, String name, Object value)
    {
        ObjectNode macroCall = (ObjectNode) macroBlock.path(PROPS).path(CALL);
        ObjectNode parameters = (ObjectNode) macroCall.path(PARAMETERS);
        String actualParameterName = getActualParameterName(parameters, name);
        if (value instanceof String stringValue) {
            parameters.put(actualParameterName, stringValue);
        } else {
            parameters.set(actualParameterName, (JsonNode) value);
        }
    }

    private String getActualParameterName(ObjectNode parameters, String name)
    {
        // Iterate the parameters to find the actual parameter name (case insensitive) since the user is free to use any
        // case for the parameter name when calling a macro.
        var iterator = parameters.fieldNames();
        while (iterator.hasNext()) {
            String actualParameterName = iterator.next();
            if (actualParameterName.equalsIgnoreCase(name)) {
                return actualParameterName;
            }
        }
        return name;
    }

    private void setMacroContent(ObjectNode macroBlock, Object value)
    {
        ObjectNode macroCall = (ObjectNode) macroBlock.path(PROPS).path(CALL);
        if (value instanceof String stringValue) {
            macroCall.put(CONTENT, stringValue);
        } else {
            macroCall.set(CONTENT, (JsonNode) value);
        }
    }
}
