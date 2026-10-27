package com.hssightline.api.mobile;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class FrameAnnotatorTests {

	@Test
	void drawsNormalizedBoxesOnJpeg() throws Exception {
		byte[] jpeg = whiteJpeg(320, 180);
		byte[] drawn = FrameAnnotator.draw(jpeg,
				List.of(Map.of("label", "사람", "box", List.of(0.25, 0.25, 0.75, 0.75))));
		BufferedImage image = ImageIO.read(new ByteArrayInputStream(drawn));
		assertThat(image.getWidth()).isEqualTo(320);
		Color edge = new Color(image.getRGB(80, 90));
		Color center = new Color(image.getRGB(160, 90));
		assertThat(edge.getBlue()).isGreaterThan(edge.getRed() + 40);
		assertThat(center.getRed()).isGreaterThan(230);
	}

	@Test
	void keepsOriginalWhenNothingToDraw() throws Exception {
		byte[] jpeg = whiteJpeg(64, 36);
		assertThat(FrameAnnotator.draw(jpeg, List.of())).isSameAs(jpeg);
		assertThat(FrameAnnotator.draw(jpeg, List.of(Map.of("box", List.of(0.5, 0.5, 0.4, 0.4))))).isSameAs(jpeg);
		assertThat(FrameAnnotator.draw(jpeg, List.of(Map.of("box", "x")))).isSameAs(jpeg);
		byte[] notJpeg = { 1, 2, 3 };
		assertThat(FrameAnnotator.draw(notJpeg, List.of(Map.of("box", List.of(0, 0, 1, 1))))).isSameAs(notJpeg);
	}

	private static byte[] whiteJpeg(int width, int height) throws Exception {
		BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = image.createGraphics();
		g.setColor(Color.WHITE);
		g.fillRect(0, 0, width, height);
		g.dispose();
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(image, "jpeg", out);
		return out.toByteArray();
	}

}
