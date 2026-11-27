package io.captain.tools.core.axml.tools;

import io.captain.tools.core.axml.tools.utils.AttributeSet;
import org.xmlpull.v1.XmlPullParser;

public interface XmlResourceParser extends XmlPullParser, AttributeSet {
    void close();
}
