package io.captain.tools.core.axml.tools.utils;

public interface AttributeSet {
    boolean getAttributeBooleanValue(int i, boolean z);

    boolean getAttributeBooleanValue(String str, String str2, boolean z);

    int getAttributeCount();

    float getAttributeFloatValue(int i, float f);

    float getAttributeFloatValue(String str, String str2, float f);

    int getAttributeIntValue(int i, int i2);

    int getAttributeIntValue(String str, String str2, int i);

    String getAttributeName(int i);

    int getAttributeNameResource(int i);

    String getAttributeNamespace(int i);

    int getAttributeResourceValue(int i, int i2);

    int getAttributeResourceValue(String str, String str2, int i);

    String getAttributeType(int i);

    int getAttributeUnsignedIntValue(int i, int i2);

    int getAttributeUnsignedIntValue(String str, String str2, int i);

    String getAttributeValue(int i);

    String getAttributeValue(String str, String str2);

    int getAttributeValueData(int i);

    int getAttributeValueType(int i);

    String getClassAttribute();

    String getIdAttribute();

    int getIdAttributeResourceValue(int i);

    int getStyleAttribute();
}
