/* *********************************************************************** *
 * project: org.matsim.*
 *                                                                         *
 * *********************************************************************** *
 *                                                                         *
 * copyright       : (C) 2026 by the members listed in the COPYING,        *
 *                   LICENSE and WARRANTY file.                            *
 * email           : info at matsim dot org                                *
 *                                                                         *
 * *********************************************************************** *
 *                                                                         *
 *   This program is free software; you can redistribute it and/or modify  *
 *   it under the terms of the GNU General Public License as published by  *
 *   the Free Software Foundation; either version 2 of the License, or     *
 *   (at your option) any later version.                                   *
 *   See also COPYING, LICENSE and WARRANTY file                           *
 *                                                                         *
 * *********************************************************************** */

package org.matsim.contrib.cablecar.evaluation;

import java.awt.BasicStroke;
import java.awt.Color;
import java.text.FieldPosition;
import java.text.NumberFormat;
import java.text.ParsePosition;
import java.util.Locale;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jfree.chart.JFreeChart;
import org.jfree.chart.axis.NumberAxis;
import org.jfree.chart.plot.CategoryPlot;
import org.jfree.chart.plot.Plot;
import org.jfree.chart.plot.ValueMarker;
import org.jfree.chart.plot.XYPlot;
import org.jfree.chart.renderer.category.CategoryItemRenderer;
import org.jfree.chart.renderer.xy.XYLineAndShapeRenderer;
import org.jfree.chart.ui.RectangleAnchor;
import org.jfree.chart.ui.TextAnchor;
import org.jfree.data.RangeType;
import org.matsim.core.utils.charts.ChartUtil;

/** The look shared by all cable car charts: English axis numbers, dashed markers, the LOS colors and the PNG output. */
public final class ChartStyle {

	private static final Logger LOG = LogManager.getLogger(ChartStyle.class);

	/** Colors of the levels of service A to F: green, light green, yellow, orange, red and dark red. */
	private static final Color[] LOS = { new Color(0, 128, 0), new Color(140, 200, 60), new Color(240, 210, 0),
			new Color(250, 150, 30), new Color(220, 40, 30), new Color(130, 0, 20) };

	/**
	 * The categorical palette of the stop chart in fixed order (design 2026-11-03 section 8): blue, orange, aqua, yellow,
	 * magenta, green, violet and red. The shown lines take the slots in order, then the access modes the next ones.
	 */
	static final Color[] PALETTE = { new Color(0x2a78d6), new Color(0xeb6834), new Color(0x1baf7a), new Color(0xeda100),
			new Color(0xe87ba4), new Color(0x008300), new Color(0x6250d6), new Color(0xe34948) };

	/** The chrome of the stop chart: background, text, gridlines and axis lines. */
	static final Color SURFACE = new Color(0xfcfcfb), INK = new Color(0x0b0b0b), INK_SECONDARY = new Color(0x52514e),
			GRIDLINE = new Color(0xe1e0d9), AXIS = new Color(0xc3c2b7);
	/** Ticks without transfers and folded access modes (light), "other lines" and the mean wait (mid), the peak band. */
	static final Color LIGHT_GRAY = new Color(0xc3c2b7), MID_GRAY = new Color(0xa8a69e), BAND = new Color(0xf0efea);

	private ChartStyle() {
	}

	/**
	 * Hours as a clock time {@code HH:MM}, cut to the minute (8.0425 h reads 08:02); hours above 24 stay, so 25.5 h reads
	 * 25:30. A new instance per call, because {@link NumberFormat} is not thread-safe.
	 */
	static NumberFormat clock() {
		return new Clock();
	}

	/**
	 * Adds the MATSim logo and writes the drawn chart as a PNG, without changing its axes or colors. A chart that cannot
	 * be drawn only logs a warning.
	 */
	static void saveWithLogo(JFreeChart drawn, String file, int width, int height) {
		try {
			ChartUtil util = new ChartUtil(drawn.getTitle() == null ? "" : drawn.getTitle().getText(), "", "") {
				{
					this.chart = drawn;
				}

				@Override
				public JFreeChart getChart() {
					return chart;
				}
			};
			util.addMatsimLogo();
			util.saveAsPng(file, width, height);
		} catch (RuntimeException | LinkageError | InternalError e) {
			LOG.warn("Could not draw the chart {}", file, e);
		}
	}

	/** The color of the level of service {@code grade} (0 for A to 5 for F) as {@code #RRGGBB}, for views outside the charts, such as the dashboard. */
	public static String losHex(int grade) {
		Color c = LOS[grade];
		return String.format(Locale.ROOT, "#%02X%02X%02X", c.getRed(), c.getGreen(), c.getBlue());
	}

	/** English tick units, so that 1000 reads "1,000", on every number axis of the chart. */
	static void english(JFreeChart chart) {
		Plot plot = chart.getPlot();
		if (plot instanceof XYPlot xy) {
			for (int i = 0; i < xy.getDomainAxisCount(); i++) {
				englishAxis(xy.getDomainAxis(i));
			}
			for (int i = 0; i < xy.getRangeAxisCount(); i++) {
				englishAxis(xy.getRangeAxis(i));
			}
		} else if (plot instanceof CategoryPlot category) {
			for (int i = 0; i < category.getRangeAxisCount(); i++) {
				englishAxis(category.getRangeAxis(i));
			}
		}
	}

	private static void englishAxis(org.jfree.chart.axis.ValueAxis axis) {
		if (axis instanceof NumberAxis number) {
			number.setStandardTickUnits(NumberAxis.createStandardTickUnits(Locale.ENGLISH));
			// every value drawn is a count, share, time or iteration; without this the minimum size below spreads
			// around small data, so mean waits of 0.03 min got an axis from -0.45 to 0.55. Set first: only
			// setAutoRangeMinimumSize recomputes the range.
			number.setRangeType(RangeType.POSITIVE);
			// single-valued data would otherwise get a hair-width range and ticks such as "-0 -0 0 0"
			number.setAutoRangeMinimumSize(1.0);
		}
	}

	/** Draws a marker at every point of the XY chart, so that a series of a single point is visible. */
	static void showShapes(JFreeChart chart) {
		if (chart.getPlot() instanceof XYPlot xy && xy.getRenderer() instanceof XYLineAndShapeRenderer renderer) {
			renderer.setDefaultShapesVisible(true);
		}
	}

	/** A dashed dark gray horizontal line at {@code y} with its label at the top right. */
	static void marker(XYPlot plot, double y, String label) {
		ValueMarker marker = new ValueMarker(y);
		marker.setPaint(Color.DARK_GRAY);
		marker.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[] { 6f, 4f }, 0f));
		marker.setLabel(label);
		marker.setLabelAnchor(RectangleAnchor.TOP_RIGHT);
		marker.setLabelTextAnchor(TextAnchor.BOTTOM_RIGHT);
		plot.addRangeMarker(marker);
	}

	/** Series 0 to 5 get the colors of the levels of service A to F. */
	static void losColors(CategoryPlot plot) {
		CategoryItemRenderer renderer = plot.getRenderer();
		for (int grade = 0; grade < LOS.length; grade++) {
			renderer.setSeriesPaint(grade, LOS[grade]);
		}
	}

	/** Applies the English axes, adds the MATSim logo and writes the PNG. A chart that cannot be drawn only logs a warning. */
	static void save(ChartUtil chart, String file, int width, int height) {
		save(chart, file, width, height, false);
	}

	/** As {@link #save(ChartUtil, String, int, int)}; with {@code integerDomain} the domain axis of an XY chart shows whole numbers only. */
	static void save(ChartUtil chart, String file, int width, int height, boolean integerDomain) {
		try {
			english(chart.getChart());
			if (integerDomain && chart.getChart().getPlot() instanceof XYPlot xy
					&& xy.getDomainAxis() instanceof NumberAxis axis) {
				axis.setStandardTickUnits(NumberAxis.createIntegerTickUnits(Locale.ENGLISH));
			}
			chart.addMatsimLogo();
			chart.saveAsPng(file, width, height);
		} catch (RuntimeException | LinkageError | InternalError e) {
			LOG.warn("Could not draw the chart {}", file, e);
		}
	}

	private static final class Clock extends NumberFormat {

		@Override
		public StringBuffer format(double hours, StringBuffer buffer, FieldPosition position) {
			// the epsilon keeps 7 + 37 / 60.0 h, which is a hair below 457 min, at 07:37
			long minutes = (long) Math.floor(hours * 60 + 1e-9);
			return buffer.append(String.format(Locale.ROOT, "%02d:%02d", Math.floorDiv(minutes, 60), Math.floorMod(minutes, 60)));
		}

		@Override
		public StringBuffer format(long hours, StringBuffer buffer, FieldPosition position) {
			return format((double) hours, buffer, position);
		}

		@Override
		public Number parse(String source, ParsePosition position) {
			throw new UnsupportedOperationException("a clock time is only written");
		}
	}
}
