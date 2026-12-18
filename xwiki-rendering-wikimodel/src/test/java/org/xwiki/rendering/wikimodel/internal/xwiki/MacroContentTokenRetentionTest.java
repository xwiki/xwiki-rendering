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
package org.xwiki.rendering.wikimodel.internal.xwiki;

import java.io.StringReader;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.xwiki.rendering.wikimodel.EmptyWemListener;
import org.xwiki.rendering.wikimodel.WikiParameters;
import org.xwiki.rendering.wikimodel.impl.WikiScannerContext;
import org.xwiki.rendering.wikimodel.internal.xwiki.xwiki20.javacc.ParseException;
import org.xwiki.rendering.wikimodel.internal.xwiki.xwiki20.javacc.SimpleCharStream;
import org.xwiki.rendering.wikimodel.internal.xwiki.xwiki20.javacc.XWikiScanner;
import org.xwiki.rendering.wikimodel.internal.xwiki.xwiki20.javacc.XWikiScannerTokenManager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verify that the XWiki 2.0 and 2.1 scanners don't keep the tokens of a macro's content in memory while parsing the
 * macro, as there is one token per character of the content.
 *
 * @version $Id$
 */
class MacroContentTokenRetentionTest
{
    private static final String CONTENT = "Some <strong>macro</strong> content";

    private static final String SOURCE = "{{html}}\n" + CONTENT + "\n{{/html}}";

    /**
     * Records the macro content.
     */
    private static final class MacroListener extends EmptyWemListener
    {
        private String content;

        @Override
        public void onMacroBlock(String macroName, WikiParameters params, String content)
        {
            this.content = content;
        }
    }

    /**
     * Records the macro content tokens and checks, when asked to, whether they can be garbage collected.
     */
    private static final class TokenTracker
    {
        private final List<WeakReference<Object>> contentTokens = new ArrayList<>();

        private boolean contentTokensCollected;

        void addContentToken(Object token)
        {
            this.contentTokens.add(new WeakReference<>(token));
        }

        void checkContentTokensCollected()
        {
            // The scanner still references the last consumed token.
            List<WeakReference<Object>> references = this.contentTokens.subList(0, this.contentTokens.size() - 1);
            // A garbage collection request isn't guaranteed to collect everything, so retry a few times.
            for (int i = 0; i < 10 && !this.contentTokensCollected; i++) {
                System.gc();
                this.contentTokensCollected = references.stream().allMatch(reference -> reference.get() == null);
            }
        }

        void assertContentTokensCollected()
        {
            // The content and the new lines around it.
            assertEquals(CONTENT.length() + 2, this.contentTokens.size());
            assertTrue(this.contentTokensCollected, "The macro content tokens are still reachable");
        }
    }

    @Test
    void xwiki20MacroContentTokensNotRetained() throws ParseException
    {
        TokenTracker tracker = new TokenTracker();
        MacroListener listener = new MacroListener();
        XWikiScannerTokenManager tokenManager =
            new XWikiScannerTokenManager(new SimpleCharStream(new StringReader(SOURCE)))
            {
                @Override
                public org.xwiki.rendering.wikimodel.internal.xwiki.xwiki20.javacc.Token getNextToken()
                {
                    org.xwiki.rendering.wikimodel.internal.xwiki.xwiki20.javacc.Token token = super.getNextToken();
                    if (token.kind == MACRO_CONTENT) {
                        tracker.addContentToken(token);
                    } else if (token.kind == MACRO_END) {
                        // The scanner is still parsing the macro when it requests the macro end token.
                        tracker.checkContentTokensCollected();
                    }
                    return token;
                }
            };

        new XWikiScanner(tokenManager).parse(new WikiScannerContext(listener));

        assertEquals(CONTENT, listener.content);
        tracker.assertContentTokensCollected();
    }

    @Test
    void xwiki21MacroContentTokensNotRetained()
        throws org.xwiki.rendering.wikimodel.internal.xwiki.xwiki21.javacc.ParseException
    {
        TokenTracker tracker = new TokenTracker();
        MacroListener listener = new MacroListener();
        org.xwiki.rendering.wikimodel.internal.xwiki.xwiki21.javacc.XWikiScannerTokenManager tokenManager =
            new org.xwiki.rendering.wikimodel.internal.xwiki.xwiki21.javacc.XWikiScannerTokenManager(
                new org.xwiki.rendering.wikimodel.internal.xwiki.xwiki21.javacc.SimpleCharStream(
                    new StringReader(SOURCE)))
            {
                @Override
                public org.xwiki.rendering.wikimodel.internal.xwiki.xwiki21.javacc.Token getNextToken()
                {
                    org.xwiki.rendering.wikimodel.internal.xwiki.xwiki21.javacc.Token token = super.getNextToken();
                    if (token.kind == MACRO_CONTENT) {
                        tracker.addContentToken(token);
                    } else if (token.kind == MACRO_END) {
                        // The scanner is still parsing the macro when it requests the macro end token.
                        tracker.checkContentTokensCollected();
                    }
                    return token;
                }
            };

        new org.xwiki.rendering.wikimodel.internal.xwiki.xwiki21.javacc.XWikiScanner(tokenManager)
            .parse(new WikiScannerContext(listener));

        assertEquals(CONTENT, listener.content);
        tracker.assertContentTokensCollected();
    }
}
