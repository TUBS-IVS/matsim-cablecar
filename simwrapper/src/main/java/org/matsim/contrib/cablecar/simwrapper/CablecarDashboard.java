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

package org.matsim.contrib.cablecar.simwrapper;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.matsim.contrib.cablecar.evaluation.ChartStyle;
import org.matsim.contrib.cablecar.supply.CablecarSupplyBuilder;
import org.matsim.simwrapper.Data;
import org.matsim.simwrapper.Dashboard;
import org.matsim.simwrapper.Header;
import org.matsim.simwrapper.Layout;
import org.matsim.simwrapper.SimWrapperConfigGroup;
import org.matsim.simwrapper.viz.Area;
import org.matsim.simwrapper.viz.BackgroundLayer;
import org.matsim.simwrapper.viz.Bar;
import org.matsim.simwrapper.viz.ColorScheme;
import org.matsim.simwrapper.viz.GenericViz;
import org.matsim.simwrapper.viz.Heatmap;
import org.matsim.simwrapper.viz.Line;
import org.matsim.simwrapper.viz.MapPlot;
import org.matsim.simwrapper.viz.Plotly;
import org.matsim.simwrapper.viz.Sankey;
import org.matsim.simwrapper.viz.Table;
import org.matsim.simwrapper.viz.TextBlock;
import org.matsim.simwrapper.viz.Tile;
import org.matsim.simwrapper.viz.TransitViewer;
import org.matsim.simwrapper.viz.Vehicles;
import org.matsim.simwrapper.viz.XYTime;

import tech.tablesaw.plotly.components.Layout.BarMode;
import tech.tablesaw.plotly.components.Marker;
import tech.tablesaw.plotly.traces.BarTrace;
import tech.tablesaw.plotly.traces.ScatterTrace;

/**
 * The cable car dashboard (design section 13): one dashboard with seven tabs, Overview, Live, Stations, Riders,
 * Operation &amp; costs, Convergence and Setup; {@code docs/dashboard.md} gives the tour.
 *
 * <p>
 * SimWrapper configures the dashboard when the run starts, before any output exists, so the dashboard names the files the
 * run <em>will</em> write, every one by {@link Data#compute}, which makes {@link DashboardDataCommand} write them when
 * the run ends. That includes the three per-iteration files the views show as they are: the command copies them from the
 * last iteration the run has, which the dashboard cannot know at the start (a termination criterion may end the run
 * early). A view is replaced by a text block that says "not available for this run" only where the run cannot make its
 * file at all: the analysis is off, or, for a finished run, the file is not there ({@link DashboardPlan}).
 *
 * <p>
 * Colors: the cable car is {@link #CYAN}, {@link #MAGENTA} and {@link #VIOLET}, the colors of the figures in the docs;
 * the levels of service A to F have the colors of the KPI charts ({@link ChartStyle#losHex}) in every view that shows
 * them as such. The SimWrapper views that take no colors (line, bar and area charts) use their own palette.
 */
public final class CablecarDashboard implements Dashboard {

	private static final Logger LOG = LogManager.getLogger(CablecarDashboard.class);

	/** The tabs, in order. Their titles are English. */
	public static final String[] TABS = { "Overview", "Live", "Stations", "Riders", "Operation & costs",
		"Convergence", "Setup" };

	public static final String CYAN = "#00E5FF";
	public static final String MAGENTA = "#FF2BD6";
	public static final String VIOLET = "#9B7BFF";
	/** The dark name plates of the stations in the Live view, under the viewer's white labels. */
	static final String PLATE = "#14141F";

	/**
	 * Plotly applies a color array point by point, so a bar chart needs one color per bar, and a bar without one gets the
	 * default color. The dashboard knows how many bars a chart can have when it is made: the iterations of the run for a
	 * chart over the iterations, the stops of the lines for a chart over the stations. If the plan cannot say how many stops
	 * there are, the colors are made for this many, and a chart with more stops would lose the colors of the extra bars.
	 */
	private static final int UNKNOWN_STOPS = 32;

	/** The color of a waiting point with fewer than one person: nobody is waiting. */
	private static final String EMPTY = "#5C6B7A";

	private final DashboardPlan plan;

	public CablecarDashboard(DashboardPlan plan) {
		this.plan = plan;
	}

	@Override
	public void configure(Header header, Layout layout, SimWrapperConfigGroup configGroup) {
		header.tab = "Cable car";
		header.title = "Cable car";
		header.description = "Demand, service quality, operation and costs of the cable car lines";
		for (String tab : TABS) {
			layout.tab(tab);
		}
		overview(layout);
		live(layout);
		stations(layout);
		riders(layout);
		operation(layout);
		convergence(layout);
		setup(layout);
	}

	/** Reference to an extra file, which {@link DashboardDataCommand} writes when the run ends. */
	private String extra(Data d, String file) {
		return d.compute(DashboardDataCommand.class, file, plan.commandArgs());
	}

	/** A whole number without decimals, else as it is: 20.0 is {@code 20}, 6.5 stays {@code 6.5}. */
	private static String number(double value) {
		return value == Math.rint(value) ? Long.toString((long) value) : Double.toString(value);
	}

	/** The bars a chart over the iterations can have: one per iteration, up to the last one of the run. */
	private int iterationPoints() {
		return plan.iteration() + 1;
	}

	/** The bars a chart over the stations can have: one per stop, or {@link #UNKNOWN_STOPS} (logged) if the plan does not know. */
	private int stopPoints() {
		OptionalInt stops = plan.stopCount();
		if (stops.isEmpty()) {
			LOG.warn("The number of stops is not known: the station charts get colors for at most {} stops", UNKNOWN_STOPS);
		}
		return stops.orElse(UNKNOWN_STOPS);
	}

	// ---- Overview

	private void overview(Layout layout) {
		String tab = TABS[0];
		if (plan.analysis()) {
			layout.row("overview-tiles", tab).el(Tile.class, (v, d) -> {
				v.title = plan.shownIteration().isPresent() ? "Key figures of iteration " + plan.shownIteration().getAsInt()
					: "Key figures of the last iteration";
				v.dataset = extra(d, DashboardData.KPI_TILES);
			});
			layout.row("overview-map", tab).el(MapPlot.class, (v, d) -> {
				v.title = "Stations by boardings, sections by peak load (% of capacity)";
				v.description = "Station size: boardings of the day. Section color: highest load of any hour.";
				v.height = 9.0;
				v.setShape(extra(d, DashboardData.MAP_GEOJSON), "key");
				v.addDataset("stations", extra(d, DashboardData.MAP_STATIONS));
				v.addDataset("sections", extra(d, DashboardData.MAP_SECTIONS));
				v.display = new MapPlot.Display();
				v.display.lineColor = new MapPlot.DisplaySettings();
				v.display.lineColor.dataset = "sections";
				v.display.lineColor.columnName = "peakLoad";
				v.display.lineColor.join = "key";
				v.display.lineColor.setColorRamp(ColorScheme.Viridis, 5, false);
				v.display.lineWidth = new MapPlot.DisplaySettings();
				v.display.lineWidth.dataset = "sections";
				v.display.lineWidth.columnName = "peakLoad";
				v.display.lineWidth.join = "key";
				v.display.lineWidth.scaleFactor = 0.1;
				v.display.radius = new MapPlot.DisplaySettings();
				v.display.radius.dataset = "stations";
				v.display.radius.columnName = "boardings";
				v.display.radius.join = "key";
				v.display.radius.scaleFactor = 0.02;
				v.display.fill = new MapPlot.DisplaySettings();
				v.display.fill.fixedColors = new String[] { MAGENTA };
			});
			layout.row("overview-rides", tab).el(Line.class, (v, d) -> {
				v.title = "Rides a day over the iterations";
				v.dataset = extra(d, DashboardData.HISTORY);
				v.x = "iteration";
				v.columns = List.of("rides");
				v.xAxisName = "Iteration";
				v.yAxisName = "Rides";
			});
		} else {
			missing(layout, tab, "overview-tiles", "Key figures, map and rides over the iterations", "the cable car analysis files");
		}
	}

	// ---- Live

	private void live(Layout layout) {
		String tab = TABS[1];
		if (plan.hasIterationFile(DashboardData.VEHICLES)) {
			layout.row("live-cabins", tab).el(Vehicles.class, (v, d) -> {
				v.title = "Cabins over the day, colored by occupancy";
				// the viewer colours a moving cabin by three codes only (CablecarVehicleAnimationWriter), not by its legend
				v.description = "Yellow: empty. Green: up to half the cabin capacity. Red: more than half. "
					+ "Grey: standing in a station. The legend of the view does not apply to the cabins.";
				v.height = 10.0;
				v.drtTrips = extra(d, DashboardData.VEHICLES);
				// the route under the cabins; the stations and their name plates over them
				v.addBackgroundLayer("route", new BackgroundLayer(extra(d, DashboardData.LIVE_ROUTE))
					.setBorderColor(plan.dashboard().cablecarColor()).setBorderWidth(5).setOpacity(0.6));
				v.addBackgroundLayer("stations", new BackgroundLayer(extra(d, DashboardData.LIVE_STATIONS))
					.setFill(MAGENTA).setBorderColor("#FFFFFF").setBorderWidth(2).setOnTop(true));
				v.addBackgroundLayer("labels", new BackgroundLayer(extra(d, DashboardData.LIVE_LABELS))
					.setFill(PLATE).setBorderColor(plan.dashboard().cablecarColor()).setBorderWidth(1).setLabel("name")
					.setOnTop(true));
			});
		} else {
			missing(layout, tab, "live-cabins", "Cabins over the day", "N.cablecar_vehicles.json.gz");
		}

		if (plan.analysis()) {
			layout.row("live-waiting", tab).el(XYTime.class, (v, d) -> {
				v.title = "People waiting at the stations, colored by their number";
				List<Double> limits = plan.dashboard().waitingBreakpoints();
				String first = number(limits.get(0));
				String second = number(limits.get(1));
				String third = number(limits.get(2));
				// The limits are an assumption of the dashboard, not a standard and not a setting of the lines: by default about
				// half a cabin of 6 to 10 seats and a few cabins. The card says so.
				v.description = "A dot per station and minute with people waiting, inside and outside the waiting area. The view "
						+ "shows one hour at a time (move the time slider); the newest dot of a station lies on top, and a queue that "
						+ "has emptied shows a grey dot. Grey: fewer than " + first + (limits.get(0) == 1 ? " person" : " persons")
						+ ", cyan: " + first + " to " + second + ", violet: " + second + " to " + third + ", magenta: " + third
						+ " and more (assumed limits, not a standard). The dots are " + number(plan.dashboard().waitingRadiusMeters())
						+ " m in radius: zoom in to the stations.";
				v.height = 8.0;
				v.file = extra(d, DashboardData.WAITING_POINTS);
				v.radius = plan.dashboard().waitingRadiusMeters();
				v.setBreakpoints(new String[] { EMPTY, CYAN, VIOLET, MAGENTA },
						limits.stream().mapToDouble(Double::doubleValue).toArray());
			});
		} else {
			missing(layout, tab, "live-waiting", "People waiting", "the cable car analysis files");
		}

		// the network and the schedule are written by every run; the command makes gzip copies of them (the source of the viewer
		// also reads zstd and plain xml, but it has not been run in a browser yet)
		layout.row("live-pt", tab).el(TransitViewer.class, (v, d) -> {
			v.title = "The pt network with the cable car highlighted";
			v.height = 10.0;
			v.network = extra(d, DashboardData.NETWORK_GZ);
			v.transitSchedule = extra(d, DashboardData.SCHEDULE_GZ);
			// the viewer takes the first rule that matches a route, and a list of rules replaces its own: without the second
			// rule every other line would be grey and missing from the legend
			v.customRouteTypes = List.of(
				TransitViewer.customRouteType("Cable car", plan.dashboard().cablecarColor()).addMatchTransportMode(CablecarSupplyBuilder.MODE),
				TransitViewer.customRouteType("Other pt", plan.dashboard().otherPtColor()).addMatchId("**"));
		});
	}

	// ---- Stations

	private void stations(Layout layout) {
		String tab = TABS[2];
		if (!plan.analysis()) {
			missing(layout, tab, "stations-queue", "The station views", "the cable car analysis files");
			return;
		}
		layout.row("stations-queue", tab).el(Area.class, (v, d) -> {
			v.title = "People waiting per minute, inside and outside the waiting areas (all stations)";
			v.dataset = extra(d, DashboardData.QUEUE_TOTAL);
			v.x = "time";
			v.columns = List.of("waiting inside", "waiting outside");
			v.xAxisName = "Time of day";
			v.yAxisName = "People";
		});

		layout.row("stations-waits", tab).el(Plotly.class, (v, d) -> {
			String waits = extra(d, DashboardData.WAITS_TOTAL);
			v.title = "Waits per " + plan.settings().binMinutes() + " minutes against the LOS bands";
			v.description = "Mean wait of the people who boarded, and the highest 95th percentile of any station. The dotted lines are where grades B to F begin.";
			v.layout = tech.tablesaw.plotly.components.Layout.builder()
				.xAxis(tech.tablesaw.plotly.components.Axis.builder().title("Hour of day").build())
				.yAxis(tech.tablesaw.plotly.components.Axis.builder().title("Wait (min)").build()).build();
			lineTrace(v, waits, "hour of day", "mean wait (min)", "Mean wait", CYAN, false);
			lineTrace(v, waits, "hour of day", "highest 95th percentile (min)", "Highest 95th percentile", MAGENTA, false);
			for (int g = 0; g < plan.settings().waitBoundsMinutes().size(); g++) {
				String column = DashboardData.losLimitColumn(plan.settings(), g);
				lineTrace(v, waits, "hour of day", column, column, ChartStyle.losHex(g + 1), true);
			}
		});

		int stopPoints = stopPoints();
		layout.row("stations-los", tab)
			.el(Plotly.class, (v, d) -> losBars(v, "LOS A to F per station, whole day (% of assessed queue entries)",
				extra(d, DashboardData.STATION_SUMMARY), "station", "los", stopPoints))
			.el(Plotly.class, (v, d) -> losBars(v, "LOS A to F per station, peak window (" + plan.settings().peakWindowMinutes()
					+ " min) (% of assessed queue entries)",
				extra(d, DashboardData.STATION_SUMMARY), "station", "peakLos", stopPoints));
		layout.row("stations-area-mu", tab).el(Table.class, (v, d) -> {
			v.title = "Waiting area: grade and area per person at the peak";
			v.dataset = extra(d, DashboardData.STATION_SUMMARY);
			v.show = List.of("station", "areaLos", "requiredArea (m2)", "areaPerPersonAtPeak (m2)");
			v.enableFilter = false;
		}).el(Bar.class, (v, d) -> {
			v.title = "Arrivals (lambda) against the service rate (mu), persons per minute at the busiest minute";
			v.dataset = extra(d, DashboardData.STATION_SUMMARY);
			v.x = "station";
			v.columns = List.of("arrivals per minute, busiest minute (λ)", "boardings per minute at busiest minute (achieved mu)",
				"nominal mu per minute");
			v.stacked = false;
		});
	}

	// ---- Riders

	private void riders(Layout layout) {
		String tab = TABS[3];
		if (!plan.analysis()) {
			missing(layout, tab, "riders-sankey", "The rider views", "the cable car analysis files");
			return;
		}
		layout.row("riders-sankey", tab).el(Sankey.class, (v, d) -> {
			v.title = "Access mode, boarding station, alighting station, egress mode";
			v.height = 9.0;
			v.csv = extra(d, DashboardData.SANKEY);
		});

		layout.row("riders-flows", tab).el(GenericViz.class, (v, d) -> {
			v.type = "flowmap";
			v.title = "Station-to-station flows (rides a day)";
			v.height = 9.0;
			// The plugin reads its locations from a geojson through boundaries, joined by boundariesJoinCol (a comment in its
			// source calls the card-level keys deprecated in favour of the metrics entries, but it has no other way to read a
			// geojson). It makes a location of every feature, so the file has the station points only.
			v.set("boundaries", extra(d, DashboardData.FLOW_STATIONS));
			v.set("boundariesJoinCol", "id");
			// Without a center and a zoom it goes to the first station at the zoom of the camera it shares with the other
			// maps of the tab, where the stations are one blob.
			plan.stationCenter().ifPresent(center -> v.set("center", List.of(center[0], center[1])));
			// the zoom is a setting (cablecar.dashboard.flowMapZoom, 11 by default: it shows a city)
			v.set("zoom", plan.dashboard().flowMapZoom());
			// a LinkedHashMap: the order of Map.of differs from one JVM to the next, and so would the file
			Map<String, Object> rides = new LinkedHashMap<>();
			rides.put("label", "Rides");
			rides.put("dataset", extra(d, DashboardData.OD_STATIONS));
			rides.put("origin", "from");
			rides.put("destination", "to");
			rides.put("flow", "rides");
			rides.put("colorScheme", "Viridis");
			v.set("metrics", List.of(rides));
		});

		modeBefore(layout, tab, "riders-mode");

		if (plan.hasIterationFile(DashboardData.TRANSFERS)) {
			layout.row("riders-transfers", tab).el(Table.class, (v, d) -> {
				v.title = "Transfers: how riders reach and leave the stations";
				v.dataset = extra(d, DashboardData.TRANSFERS);
				v.enableFilter = false;
			});
		} else {
			missing(layout, tab, "riders-transfers", "Transfers", "N.cablecar_transfers.csv");
		}
	}

	/** The mode before the cable car trip over the iterations, as stacked bars. */
	private void modeBefore(Layout layout, String tab, String row) {
		layout.row(row, tab).el(Bar.class, (v, d) -> {
			v.title = "Mode before the cable car, over the iterations (trips)";
			v.dataset = extra(d, DashboardData.MODE_BEFORE);
			v.x = "iteration";
			v.columns = DashboardData.MODES;
			v.stacked = true;
			v.xAxisName = "Iteration";
			v.yAxisName = "Cable car trips";
		});
	}

	// ---- Operation & costs

	private void operation(Layout layout) {
		String tab = TABS[4];
		if (!plan.analysis()) {
			missing(layout, tab, "operation-heatmap", "The operation and cost views", "the cable car analysis files");
			return;
		}
		layout.row("operation-heatmap", tab).el(Heatmap.class, (v, d) -> {
			v.title = "Section load per hour (% of the capacity)";
			v.description = "Clock hours. Where the run goes on past 24:00, those hours are shown in the clock hour of the next day (25:00 in 01:00), the larger load where both exist.";
			v.dataset = extra(d, DashboardData.SECTION_HEATMAP);
			v.y = "section";
			v.columns = DashboardData.HOURS;
			v.xAxisTitle = "Hour";
			v.yAxisTitle = "Section and direction";
			v.showLabels = true;
		});

		layout.row("operation-load", tab).el(Table.class, (v, d) -> {
			v.title = "Load factor and operation of the lines";
			v.dataset = extra(d, DashboardData.LINE_KPIS);
			v.enableFilter = false;
		});

		if (plan.hasIterationFile(DashboardData.COSTS)) {
			layout.row("operation-costs", tab).el(Bar.class, (v, d) -> {
				v.title = "Costs per day by component, cable car beside bus";
				v.dataset = extra(d, DashboardData.COSTS);
				v.x = "line";
				v.columns = List.of("capital", "staff", "maintenance", "insurance", "energy", "overhead");
				v.stacked = true;
				v.yAxisName = "Costs per day";
			}).el(Table.class, (v, d) -> {
				v.title = "Cost per passenger and per passenger-km";
				v.dataset = extra(d, DashboardData.COSTS);
				v.show = List.of("mode", "line", "total", "passengers", "passengerKm", "costPerPassenger",
					"costPerPassengerKm", "kWhPerPassengerKm", "fareRevenue");
				v.enableFilter = false;
			});
		} else {
			missing(layout, tab, "operation-costs", "Costs", "N.cablecar_costs.csv");
		}

		// the views show the hourly sums of the energy file, not the file itself (DashboardData.ENERGY_HOURLY)
		if (plan.hasIterationFile("cablecar_energy.csv")) {
			layout.row("operation-energy", tab).el(Area.class, (v, d) -> {
				v.title = "Power per hour: drawn and recuperated (kW)";
				v.dataset = extra(d, DashboardData.ENERGY_HOURLY);
				v.x = "hour";
				v.columns = List.of("power drawn (kW)", "power recuperated (kW)");
				v.xAxisName = "Hour";
				v.yAxisName = "kW";
			}).el(Line.class, (v, d) -> {
				v.title = "Net power per hour (kW): drawn minus recuperated, negative is net feed-in";
				v.dataset = extra(d, DashboardData.ENERGY_HOURLY);
				v.x = "hour";
				v.columns = List.of("net power (kW)");
				v.xAxisName = "Hour";
				v.yAxisName = "kW";
			});
		} else {
			missing(layout, tab, "operation-energy", "Energy per hour", "N.cablecar_energy.csv");
		}
	}

	// ---- Convergence

	private void convergence(Layout layout) {
		String tab = TABS[5];
		if (!plan.analysis()) {
			missing(layout, tab, "convergence-rides-waits", "The KPI history", "the cable car analysis files");
			return;
		}
		layout.row("convergence-rides-waits", tab).el(Line.class, (v, d) -> {
			v.title = "Rides a day";
			v.dataset = extra(d, DashboardData.HISTORY);
			v.x = "iteration";
			v.columns = List.of("rides");
			v.xAxisName = "Iteration";
		}).el(Line.class, (v, d) -> {
			v.title = "Waits (s): mean, and highest 95th percentile of the lines";
			v.dataset = extra(d, DashboardData.HISTORY);
			v.x = "iteration";
			v.columns = List.of("waitMean", "waitP95");
			v.xAxisName = "Iteration";
		});
		int iterationPoints = iterationPoints();
		layout.row("convergence-los", tab).el(Plotly.class, (v, d) -> losBars(v,
			"Share of assessed queue entries by level of service, over the iterations (%)", extra(d, DashboardData.HISTORY),
			"iteration", "los", iterationPoints));
		modeBefore(layout, tab, "convergence-mode");
	}

	// ---- Setup

	private void setup(Layout layout) {
		String tab = TABS[6];
		layout.row("setup-table", tab).el(Table.class, (v, d) -> {
			v.title = "Technology, windows, profiles, access times, sample size, fare and cost assumptions";
			v.dataset = extra(d, DashboardData.SETUP);
			v.showAllRows = true;
		});
		layout.row("setup-text", tab).el(TextBlock.class, (v, d) -> {
			v.title = "Where the set-up comes from";
			v.content = "The rows with Specification are the expanded specification of the run (output_cablecar.xml), "
				+ "Config rows are the cable car group and the sample size of the output config, and Costs rows are "
				+ "the effective cost parameters (output_cablecarCosts.xml). Prices are in the currency of the cost file.";
		});
	}

	// ---- helpers

	/** A text block in place of a view whose files the run cannot make. */
	private static void missing(Layout layout, String tab, String row, String what, String file) {
		LOG.info("The view '{}' of the tab {} is a text block: {} is not written", row, tab, file);
		layout.row(row, tab).el(TextBlock.class, (v, d) -> {
			v.title = what;
			v.content = what + " is not available for this run: " + file + " is not written.";
		});
	}

	/**
	 * Stacked bars of the six LOS shares in the columns {@code prefix}A to {@code prefix}F, in the colors of the KPI charts.
	 * Plotly applies a color array point by point, so the color is repeated once per bar the chart can have ({@code points}).
	 * The marker size stays at the one entry tablesaw gives it: bars ignore it, and an array per bar would only be padding.
	 */
	private static void losBars(Plotly plot, String title, String file, String x, String prefix, int points) {
		plot.title = title;
		plot.layout = tech.tablesaw.plotly.components.Layout.builder().barMode(BarMode.STACK).build();
		for (int g = 0; g < DashboardData.LOS.length; g++) {
			String[] colors = new String[points];
			Arrays.fill(colors, ChartStyle.losHex(g));
			plot.addTrace(BarTrace.builder(Plotly.OBJ_INPUT, Plotly.INPUT).name("LOS " + DashboardData.LOS[g])
					.marker(Marker.builder().color(colors).build()).build(),
				plot.addDataset(file).mapping().x(x).y(prefix + DashboardData.LOS[g]));
		}
	}

	/** One line trace of a column, solid or dotted. */
	private static void lineTrace(Plotly plot, String file, String x, String y, String name, String color, boolean dotted) {
		tech.tablesaw.plotly.components.Line.LineBuilder line = tech.tablesaw.plotly.components.Line.builder().color(color);
		if (dotted) {
			line.dash(tech.tablesaw.plotly.components.Line.Dash.DOT);
		}
		plot.addTrace(ScatterTrace.builder(Plotly.INPUT, Plotly.INPUT).name(name).mode(ScatterTrace.Mode.LINE)
				.line(line.build()).build(),
			plot.addDataset(file).mapping().x(x).y(y));
	}
}
