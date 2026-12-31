-keep class org.webrtc.** { *; }
-dontwarn org.webrtc.**

# PDFBox uses JPEG2000 support only when the optional JP2Android codec is present.
# Text extraction does not require this optional image decoder.
-dontwarn com.gemalto.jp2.JP2Decoder
-dontwarn com.tom_roush.pdfbox.filter.JPXFilter
