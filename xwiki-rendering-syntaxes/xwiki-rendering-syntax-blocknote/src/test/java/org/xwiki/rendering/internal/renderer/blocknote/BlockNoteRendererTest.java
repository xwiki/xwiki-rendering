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

import java.io.StringReader;

import jakarta.inject.Inject;
import jakarta.inject.Named;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.xwiki.component.manager.ComponentManager;
import org.xwiki.rendering.block.XDOM;
import org.xwiki.rendering.parser.Parser;
import org.xwiki.rendering.renderer.BlockRenderer;
import org.xwiki.rendering.renderer.printer.DefaultWikiPrinter;
import org.xwiki.test.LogLevel;
import org.xwiki.test.annotation.AfterComponent;
import org.xwiki.test.annotation.AllComponents;
import org.xwiki.test.junit5.LogCaptureExtension;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.mockito.MockitoComponentManager;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Unit tests for {@link BlockNoteRenderer}.
 *
 * @version $Id$
 */
@ComponentTest
@AllComponents
class BlockNoteRendererTest
{
    @RegisterExtension
    private LogCaptureExtension logCapture = new LogCaptureExtension(LogLevel.DEBUG);

    @Inject
    @Named("xwiki/2.1")
    private Parser parser;

    @Inject
    @Named("blocknote/1.0")
    private BlockRenderer renderer;

    @AfterComponent
    void afterComponent(MockitoComponentManager componentManager) throws Exception
    {
        // The renderer looks up the context component manager when it is initialized, which happens when it is
        // injected in the test.
        componentManager.registerComponent(ComponentManager.class, "context", componentManager);
    }

    @Test
    void renderInvalidStyle() throws Exception
    {
        XDOM xdom = this.parser.parse(new StringReader("(% style=\"color:red;invalid\" %)\ntext"));

        DefaultWikiPrinter printer = new DefaultWikiPrinter();
        this.renderer.render(xdom, printer);

        // The invalid CSS declaration is skipped, the valid one is kept.
        assertEquals("""
            [ {
              "type" : "paragraph",
              "props" : {
                "textColor" : "red"
              },
              "content" : "text"
            } ]""", printer.toString());

        // The parsing error is logged at debug level instead of being printed to the standard error output.
        assertEquals("Invalid CSS in the style parameter [color:red;invalid] at column [17]: [Error in declaration."
            + " (Invalid token \"<EOF>\". Was expecting one of: <S>, \":\".)]", this.logCapture.getMessage(0));
    }
}
