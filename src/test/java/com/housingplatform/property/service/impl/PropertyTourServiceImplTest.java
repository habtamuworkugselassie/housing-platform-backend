package com.housingplatform.property.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.housingplatform.shared.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PropertyTourServiceImplTest {

    @ParameterizedTest
    @ValueSource(
            strings = {
                "https://kuula.co/share/collection/abc",
                "https://my.matterport.com/show/?m=abc",
                "https://momento360.com/e/u/abc",
                "https://app.cloudpano.com/tours/abc",
                "https://www.theasys.io/viewer/abc",
                "https://panoee.com/abc",
                "https://tourmkr.com/F1abc",
                "https://www.youtube.com/embed/abc",
                "https://youtu.be/abc",
                "https://tours.kuula.co/abc"
            })
    void linksFromKnown360HostsAreAccepted(String url) {
        assertThat(PropertyTourServiceImpl.validateExternalUrl("  " + url + " ")).isEqualTo(url);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "http://kuula.co/share/abc",
                "https://kuula.co.evil.com/abc",
                "https://evilkuula.co/abc",
                "https://kuula.co@evil.com/abc",
                "javascript:alert(1)",
                "https://example.com/tour",
                "not a link"
            })
    void otherLinksAreRefused(String url) {
        assertThatThrownBy(() -> PropertyTourServiceImpl.validateExternalUrl(url))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("https link from a 360° tour service");
    }

    @Test
    void aBlankLinkClearsTheTourLink() {
        assertThat(PropertyTourServiceImpl.validateExternalUrl(null)).isNull();
        assertThat(PropertyTourServiceImpl.validateExternalUrl("   ")).isNull();
    }

    @Test
    void webpSizesAreReadFromTheHeader() {
        // VP8X (extended): canvas width-1 and height-1 as 24-bit little-endian at 24 and 27.
        byte[] vp8x = webpHeader("VP8X");
        put24(vp8x, 24, 6000 - 1);
        put24(vp8x, 27, 3000 - 1);
        assertThat(PropertyTourServiceImpl.ImageKind.sniff(vp8x))
                .isEqualTo(PropertyTourServiceImpl.ImageKind.WEBP);
        assertThat(PropertyTourServiceImpl.ImageKind.webpSize(vp8x)).containsExactly(6000, 3000);

        // VP8 (lossy): start code then 14-bit width and height.
        byte[] vp8 = webpHeader("VP8 ");
        vp8[23] = (byte) 0x9D;
        vp8[24] = 0x01;
        vp8[25] = 0x2A;
        vp8[26] = (byte) (4096 & 0xFF);
        vp8[27] = (byte) (4096 >> 8);
        vp8[28] = (byte) (2048 & 0xFF);
        vp8[29] = (byte) (2048 >> 8);
        assertThat(PropertyTourServiceImpl.ImageKind.webpSize(vp8)).containsExactly(4096, 2048);

        // VP8L (lossless): signature then 14 bits of width-1 and 14 of height-1.
        byte[] vp8l = webpHeader("VP8L");
        vp8l[20] = 0x2F;
        long bits = (2000 - 1) | ((long) (1000 - 1) << 14);
        for (int i = 0; i < 4; i++) {
            vp8l[21 + i] = (byte) (bits >> (8 * i));
        }
        assertThat(PropertyTourServiceImpl.ImageKind.webpSize(vp8l)).containsExactly(2000, 1000);
    }

    @Test
    void unknownBytesAreNotAnImage() {
        assertThat(PropertyTourServiceImpl.ImageKind.sniff("hello world, not a picture".getBytes()))
                .isNull();
    }

    private static byte[] webpHeader(String chunk) {
        byte[] h = new byte[64];
        System.arraycopy("RIFF".getBytes(), 0, h, 0, 4);
        System.arraycopy("WEBP".getBytes(), 0, h, 8, 4);
        System.arraycopy(chunk.getBytes(), 0, h, 12, 4);
        return h;
    }

    private static void put24(byte[] h, int at, int value) {
        h[at] = (byte) value;
        h[at + 1] = (byte) (value >> 8);
        h[at + 2] = (byte) (value >> 16);
    }
}
