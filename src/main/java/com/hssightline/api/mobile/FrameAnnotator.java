package com.hssightline.api.mobile;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;

/**
 * 실시간 장면 JPEG에 감지 박스를 그린다(명세서 IF-04 "감지 박스 포함 최신 장면").
 * 박스는 AI 서비스가 준 0~1 비율 좌표 [left, top, right, bottom]이다. 그리지 못하면 원본을 돌려준다.
 */
final class FrameAnnotator {

	private static final Color BOX = new Color(0x6F, 0x9B, 0xFF);

	private FrameAnnotator() {
	}

	static byte[] draw(byte[] jpeg, List<Map<String, Object>> detections) {
		if (detections.isEmpty()) {
			return jpeg;
		}
		try {
			BufferedImage source = ImageIO.read(new ByteArrayInputStream(jpeg));
			if (source == null) {
				return jpeg;
			}
			BufferedImage image = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_RGB);
			Graphics2D g = image.createGraphics();
			try {
				g.drawImage(source, 0, 0, null);
				g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
				g.setColor(BOX);
				float stroke = Math.max(2f, Math.min(image.getWidth(), image.getHeight()) / 180f);
				g.setStroke(new BasicStroke(stroke));
				boolean drawn = false;
				for (Map<String, Object> detection : detections) {
					double[] box = box(detection.get("box"));
					if (box == null) {
						continue;
					}
					int x1 = (int) Math.round(box[0] * (image.getWidth() - 1));
					int y1 = (int) Math.round(box[1] * (image.getHeight() - 1));
					int x2 = (int) Math.round(box[2] * (image.getWidth() - 1));
					int y2 = (int) Math.round(box[3] * (image.getHeight() - 1));
					if (x2 > x1 && y2 > y1) {
						g.drawRect(x1, y1, x2 - x1, y2 - y1);
						drawn = true;
					}
				}
				if (!drawn) {
					return jpeg;
				}
			}
			finally {
				g.dispose();
			}
			return encode(image);
		}
		catch (IOException | RuntimeException ex) {
			return jpeg;
		}
	}

	private static double[] box(Object value) {
		if (!(value instanceof List<?> list) || list.size() < 4) {
			return null;
		}
		double[] box = new double[4];
		for (int i = 0; i < 4; i++) {
			if (!(list.get(i) instanceof Number n) || !Double.isFinite(n.doubleValue())) {
				return null;
			}
			box[i] = Math.max(0, Math.min(1, n.doubleValue()));
		}
		return box;
	}

	private static byte[] encode(BufferedImage image) throws IOException {
		Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
		if (!writers.hasNext()) {
			throw new IOException("No JPEG writer");
		}
		ImageWriter writer = writers.next();
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		try (ImageOutputStream stream = ImageIO.createImageOutputStream(out)) {
			writer.setOutput(stream);
			ImageWriteParam param = writer.getDefaultWriteParam();
			param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
			param.setCompressionQuality(0.85f);
			writer.write(null, new IIOImage(image, null, null), param);
		}
		finally {
			writer.dispose();
		}
		return out.toByteArray();
	}

}
