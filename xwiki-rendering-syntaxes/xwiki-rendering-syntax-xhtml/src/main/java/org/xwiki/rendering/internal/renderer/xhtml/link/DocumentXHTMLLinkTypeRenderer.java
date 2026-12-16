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
package org.xwiki.rendering.internal.renderer.xhtml.link;

import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.inject.Inject;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.slf4j.Logger;
import org.xwiki.component.annotation.Component;
import org.xwiki.component.annotation.InstantiationStrategy;
import org.xwiki.component.descriptor.ComponentInstantiationStrategy;
import org.xwiki.component.manager.ComponentLookupException;
import org.xwiki.component.phase.Initializable;
import org.xwiki.component.phase.InitializationException;
import org.xwiki.rendering.internal.renderer.reference.link.WantedLinkTitleGenerator;
import org.xwiki.rendering.listener.reference.DocumentResourceReference;
import org.xwiki.rendering.listener.reference.ResourceReference;
import org.xwiki.rendering.renderer.reference.link.LinkLabelGenerator;
import org.xwiki.rendering.wiki.WikiModel;

/**
 * Handle XHTML rendering for links to documents.
 *
 * @version $Id$
 * @since 2.5M2
 */
@Component(hints = {"doc", "page"})
@InstantiationStrategy(ComponentInstantiationStrategy.PER_LOOKUP)
public class DocumentXHTMLLinkTypeRenderer extends AbstractXHTMLLinkTypeRenderer implements Initializable
{
    /**
     * The class attribute 'wikilink'.
     */
    private static final String WIKILINK = "wikilink";

    /**
     * The class of the span wrapping a link to a document that does not exist.
     */
    private static final String WANTED_LINK_CLASS = "wikicreatelink";

    /**
     * The class marking a wanted link whose title was generated rather than authored.
     */
    private static final String GENERATED_TITLE_CLASS = "wikigeneratedlinktitle";

    @Inject
    private Logger logger;

    /**
     * Used to generate the link targeting a local document.
     */
    private WikiModel wikiModel;

    /**
     * Used to generate a link label.
     */
    @Inject
    private LinkLabelGenerator linkLabelGenerator;

    /**
     * Used to generate a link title.
     */
    @Inject
    private WantedLinkTitleGenerator defaultTitleGenerator;

    @Override
    public void initialize() throws InitializationException
    {
        // Try to find a WikiModel implementation and set it if it can be found. If not it means we're in
        // non wiki mode (i.e. no attachment in wiki documents and no links to documents for example).
        try {
            this.wikiModel = this.componentManager.getInstance(WikiModel.class);
        } catch (ComponentLookupException e) {
            // There's no WikiModel implementation available. this.wikiModel stays null.
        }
    }

    @Override
    public void beginLink(ResourceReference reference, boolean freestanding, Map<String, String> parameters)
    {
        if (this.wikiModel == null) {
            super.beginLink(reference, freestanding, parameters);
        } else {
            beginInternalLink(reference, parameters);
        }
    }

    @Override
    protected String computeLabel(ResourceReference reference)
    {
        return this.linkLabelGenerator.generate(reference);
    }

    /**
     * Look for a {@link WantedLinkTitleGenerator} with a role hint matching the reference scheme, so that the title
     * can be adapted to the kind of resource being referenced. When no such component is registered, which is the
     * case when the rendering runs on its own, the default generator is used instead.
     *
     * @param reference the reference for which to find a title generator
     * @return the title generator to use for the passed reference, never {@code null}
     */
    private WantedLinkTitleGenerator getTitleGenerator(ResourceReference reference)
    {
        String scheme = reference.getType().getScheme();
        if (this.componentManager.hasComponent(WantedLinkTitleGenerator.class, scheme)) {
            try {
                return this.componentManager.getInstance(WantedLinkTitleGenerator.class, scheme);
            } catch (ComponentLookupException e) {
                this.logger.warn("Failed to load the [{}] component with hint [{}] to generate the wanted link "
                    + "title for reference [{}]. Using the default generator instead. Cause: [{}]",
                    WantedLinkTitleGenerator.class.getName(), scheme, reference,
                    ExceptionUtils.getRootCauseMessage(e));
                this.logger.debug("Full stack trace of the wanted link title generator lookup failure:", e);
            }
        }
        return this.defaultTitleGenerator;
    }

    /**
     * @param reference the reference for which to compute the title
     * @return the title to display on the wanted link rendered for the passed reference
     */
    private String computeWantedLinkTitle(ResourceReference reference)
    {
        WantedLinkTitleGenerator titleGenerator = getTitleGenerator(reference);
        return titleGenerator.generateWantedLinkTitle(reference);
    }

    @Override
    protected void beginLinkExtraAttributes(ResourceReference reference, Map<String, String> spanAttributes,
        Map<String, String> anchorAttributes)
    {
        if (StringUtils.isEmpty(reference.getReference())) {
            renderAutoLink(reference, spanAttributes, anchorAttributes);
        } else {
            anchorAttributes.put(XHTMLLinkRenderer.HREF, reference.getReference());
        }
    }

    /**
     * Start of an internal link.
     *
     * @param reference the reference to the link
     * @param parameters a generic list of parameters. Example: style="background-color: blue"
     */
    private void beginInternalLink(ResourceReference reference,
        Map<String, String> parameters)
    {
        Map<String, String> spanAttributes = new LinkedHashMap<String, String>();
        Map<String, String> anchorAttributes = new LinkedHashMap<String, String>();

        // Add all parameters to the A attributes
        anchorAttributes.putAll(parameters);

        if (StringUtils.isEmpty(reference.getReference())) {
            spanAttributes.put(CLASS, WIKILINK);
            renderAutoLink(reference, spanAttributes, anchorAttributes);
        } else if (this.wikiModel.isDocumentAvailable(reference)) {
            spanAttributes.put(CLASS, WIKILINK);
            anchorAttributes.put(XHTMLLinkRenderer.HREF, this.wikiModel.getDocumentViewURL(reference));
        } else {
            // The wiki document doesn't exist.
            spanAttributes.put(CLASS, WANTED_LINK_CLASS);
            anchorAttributes.put(XHTMLLinkRenderer.HREF, this.wikiModel.getDocumentEditURL(reference));
            if (!parameters.containsKey(TITLE)) {
                addGeneratedTitle(reference, spanAttributes, anchorAttributes);
            }
        }

        getXHTMLWikiPrinter().printXMLStartElement(SPAN, spanAttributes);
        getXHTMLWikiPrinter().printXMLStartElement(XHTMLLinkRenderer.ANCHOR, anchorAttributes);
    }

    /**
     * Add the generated title of a wanted link, if any. The title goes on the anchor and not on the span because the
     * accessible description of a link is only computed from the link element itself. The span is marked so that the
     * XHTML parser can tell this title from an authored one and drop it.
     *
     * @param reference the reference to the wanted link
     * @param spanAttributes the attributes of the span wrapping the link
     * @param anchorAttributes the attributes of the anchor
     */
    private void addGeneratedTitle(ResourceReference reference, Map<String, String> spanAttributes,
        Map<String, String> anchorAttributes)
    {
        String title = computeWantedLinkTitle(reference);
        if (title != null) {
            spanAttributes.put(CLASS, WANTED_LINK_CLASS + ' ' + GENERATED_TITLE_CLASS);
            anchorAttributes.put(TITLE, title);
        }
    }

    /**
     * @param reference the reference to the link
     * @param spanAttributes the span element where to put the class
     * @param aAttributes the anchor element where to put the reference
     */
    private void renderAutoLink(ResourceReference reference, Map<String, String> spanAttributes,
        Map<String, String> aAttributes)
    {
        spanAttributes.put(CLASS, WIKILINK);

        StringBuilder buffer = new StringBuilder();
        String queryString = reference.getParameter(DocumentResourceReference.QUERY_STRING);
        if (queryString != null) {
            buffer.append('?');
            buffer.append(queryString);
        }
        buffer.append('#');
        String anchor = reference.getParameter(DocumentResourceReference.ANCHOR);
        if (anchor != null) {
            buffer.append(anchor);
        }

        aAttributes.put(XHTMLLinkRenderer.HREF, buffer.toString());
    }

    @Override
    protected boolean isExternalLink(ResourceReference reference)
    {
        return false;
    }
}
