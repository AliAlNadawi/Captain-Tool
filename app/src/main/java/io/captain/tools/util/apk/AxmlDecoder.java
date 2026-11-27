package io.captain.tools.util.apk;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.util.Log;

import androidx.annotation.NonNull;

import com.reandroid.arsc.chunk.xml.ResXmlDocument;
import com.reandroid.arsc.chunk.xml.ResXmlPullParser;
import com.reandroid.arsc.io.BlockReader;

import org.xmlpull.v1.XmlPullParser;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.PrintStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public class AxmlDecoder {
    private static final String TAG = "AxmlDecoder";

    public static String decodeManifest(Context context, String packageName) {
        try {
            PackageManager pm = context.getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(packageName, 0);
            File apkFile = new File(ai.sourceDir);

            try (ZipFile zip = new ZipFile(apkFile)) {
                ZipEntry entry = zip.getEntry("AndroidManifest.xml");
                if (entry != null) {
                    try (InputStream is = zip.getInputStream(entry)) {
                        return decode(is);
                    }
                }
            }
        } catch (Exception e) {
            io.captain.tools.util.ZLog.e("Error decoding manifest", e);
        }
        return "Error: Could not decode AndroidManifest.xml";
    }

    public static String decode(InputStream is) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) != -1) {
            bos.write(buf, 0, n);
        }
        byte[] data = bos.toByteArray();

        ResXmlDocument resXmlDocument = new ResXmlDocument();
        resXmlDocument.readBytes(new BlockReader(data));
        
        ResXmlPullParser parser = new ResXmlPullParser(resXmlDocument);
        ByteArrayOutputStream outBos = new ByteArrayOutputStream();
        PrintStream out = new PrintStream(outBos);
        
        StringBuilder indent = new StringBuilder();
        final String indentStep = "  ";
        out.println("<?xml version=\"1.0\" encoding=\"utf-8\"?>");
        
        while (true) {
            int type = parser.next();
            if (type == XmlPullParser.END_DOCUMENT) break;
            
            switch (type) {
                case XmlPullParser.START_TAG:
                    out.print(indent + "<" + getPrefix(parser.getPrefix()) + parser.getName());
                    indent.append(indentStep);
                    
                    for (int i = 0; i < parser.getAttributeCount(); i++) {
                        out.print("\n" + indent + getPrefix(parser.getAttributePrefix(i)) + parser.getAttributeName(i) + "=\"" + parser.getAttributeValue(i) + "\"");
                    }
                    out.println(">");
                    break;
                    
                case XmlPullParser.END_TAG:
                    if (indent.length() >= indentStep.length()) {
                        indent.setLength(indent.length() - indentStep.length());
                    }
                    out.println(indent + "</" + getPrefix(parser.getPrefix()) + parser.getName() + ">");
                    break;
                    
                case XmlPullParser.TEXT:
                    out.println(indent + parser.getText());
                    break;
            }
        }
        return outBos.toString();
    }

    private static String getPrefix(String prefix) {
        return (prefix == null || prefix.isEmpty()) ? "" : prefix + ":";
    }
}