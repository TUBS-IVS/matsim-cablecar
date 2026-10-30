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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.matsim.contrib.cablecar.evaluation.ChartStyle;
import org.matsim.contrib.cablecar.supply.CablecarSupplyBuilder;
import org.matsim.simwrapper.Dashboard;
import org.matsim.simwrapper.Header;
import org.matsim.simwrapper.Layout;
import org.matsim.simwrapper.SimWrapperConfigGroup;
import org.matsim.simwrapper.viz.Area;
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
 * The dashboard reads the analysis files of the run, which {@link RunFiles} finds, and the small extra files that
 * {@link DashboardData} writes next to them when the dashboard is configured. A view whose files the run does not have
 * (the costs of a run from before they existed, say) is replaced by a text block that says so.
 *
 * <p>
 * Colors: the cable car is {@link #CYAN}, {@link #MAGENTA} and {@link #VIOLET}, the colors of the figures in the docs;
 * the levels of service A to F have the colors of the KPI charts ({@link ChartStyle#losHex}) in every view that shows
 * them as such. The SimWrapper views that take no colors (line, bar and area charts) use their own palette.
 */
public final class CablecarDashboard implements Dashboard {

	/** The tabs, in order. Their titles are English. */
	public static final String[] TABS = { "Overview", "Live", "Stations", "Riders", "Operation & costs",
		"Convergence", "Setup" };

	public static final String CYAN = "#00E5FF";
	public static final String MAGENTA = "#FF2BD6";
	public static final String VIOLET = "#9B7BFF";

	private final RunFiles files;

	public CablecarDashboard(RunFiles files) {
		this.files = files;
	}

	@Override
	public void configure(Header header, Layout layout, SimWrapperConfigGroup configGroup) {
		header.tab = "Cable car";
		header.title = "Cable car";
		header.description = "Demand, service quality, operation and costs of the cable car lines";
		DashboardData.write(files);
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

	// ---- Overview

	private void overview(Layout layout) {
		String tab = TABS[0];
		Optional<String> tiles = extra(DashboardData.KPI_TILES);
		if (tiles.isPresent()) {
			layout.row("overview-tiles", tab).el(Tile.class, (v, d) -> {
				v.title = "Key figures of the last iteration";
				v.dataset = tiles.get();
			});
		} else {
			missing(layout, tab, "overview-tiles", "Key figures", DashboardData.KPI_TILES);
		}

		Optional<String> geometry = extra(DashboardData.MAP_GEOJSON);
		Optional<String> stations = extra(DashboardData.MAP_STATIONS);
		Optional<String> sections = extra(DashboardData.MAP_SECTIONS);
		if (geometry.isPresent() && stations.isPresent() && sections.isPresent()) {
			layout.row("overview-map", tab).el(MapPlot.class, (v, d) -> {
				v.title = "Stations by boardings, sections by peak load (% of capacity)";
				v.description = "Station size: boardings of the day. Section color: highest load of any hour.";
				v.height = 9.0;
				v.setShape(geometry.get(), "key");
				v.addDataset("stations", stations.get());
				v.addDataset("sections", sections.get());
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
		} else {
			missing(layout, tab, "overview-map", "Line map", DashboardData.MAP_GEOJSON + ", " + DashboardData.MAP_STATIONS
				+ " or " + DashboardData.MAP_SECTIONS);
		}

		Optional<String> history = extra(DashboardData.HISTORY);
		if (history.isPresent()) {
			layout.row("overview-rides", tab).el(Line.class, (v, d) -> {
				v.title = "Rides a day over the iterations";
				v.dataset = history.get();
				v.x = "iteration";
				v.columns = List.of("rides");
				v.xAxisName = "Iteration";
				v.yAxisName = "Rides";
			});
		} else {
			missing(layout, tab, "overview-rides", "Rides over the iterations", DashboardData.HISTORY);
		}
	}

	// ---- Live

	private void live(Layout layout) {
		String tab = TABS[1];
		Optional<String> vehicles = iteration("cablecar_vehicles.json.gz");
		if (vehicles.isPresent()) {
			layout.row("live-cabins", tab).el(Vehicles.class, (v, d) -> {
				v.title = "Cabins over the day, colored by occupancy";
				v.description = "Grey: empty or standing in a station. Green to red: up to 25, 50, 75 and 100 % of the cabin capacity.";
				v.height = 10.0;
				v.drtTrips = vehicles.get();
			});
		} else {
			missing(layout, tab, "live-cabins", "Cabins over the day", "N.cablecar_vehicles.json.gz");
		}

		Optional<String> waiting = extra(DashboardData.WAITING_POINTS);
		if (waiting.isPresent()) {
			layout.row("live-waiting", tab).el(XYTime.class, (v, d) -> {
				v.title = "People waiting at the stations, colored by their number";
				v.description = "One point per station, colored by the number of people waiting inside and outside (cyan below 5, violet up to 20, magenta above); the time is in seconds of the day.";
				v.height = 8.0;
				v.file = waiting.get();
				v.radius = 30.0;
				v.setBreakpoints(new String[] { CYAN, VIOLET, MAGENTA }, 5, 20);
			});
		} else {
			missing(layout, tab, "live-waiting", "People waiting", DashboardData.WAITING_POINTS);
		}

		Optional<String> network = viewerFile("output_network.xml");
		Optional<String> schedule = viewerFile("output_transitSchedule.xml");
		if (network.isPresent() && schedule.isPresent()) {
			layout.row("live-pt", tab).el(TransitViewer.class, (v, d) -> {
				v.title = "The pt network with the cable car highlighted";
				v.height = 10.0;
				v.network = network.get();
				v.transitSchedule = schedule.get();
				v.customRouteTypes = List.of(
					TransitViewer.customRouteType("Cable car", CYAN).addMatchTransportMode(CablecarSupplyBuilder.MODE));
			});
		} else {
			missing(layout, tab, "live-pt", "The pt network", "output_network.xml and output_transitSchedule.xml");
		}
	}

	// ---- Stations

	private void stations(Layout layout) {
		String tab = TABS[2];
		Optional<String> queue = extra(DashboardData.QUEUE_TOTAL);
		if (queue.isPresent()) {
			layout.row("stations-queue", tab).el(Area.class, (v, d) -> {
				v.title = "People waiting per minute, inside and outside the waiting areas (all stations)";
				v.dataset = queue.get();
				v.x = "time";
				v.columns = List.of("waiting inside", "waiting outside");
				v.xAxisName = "Time of day";
				v.yAxisName = "People";
			});
		} else {
			missing(layout, tab, "stations-queue", "Queue per minute", DashboardData.QUEUE_TOTAL);
		}

		Optional<String> waits = extra(DashboardData.WAITS_TOTAL);
		if (waits.isPresent()) {
			layout.row("stations-waits", tab).el(Plotly.class, (v, d) -> {
				v.title = "Waits per 15 minutes against the LOS bands";
				v.description = "Mean wait of the people who boarded, and the highest 95th percentile of any station. The dotted lines are where grades B to F begin.";
				v.layout = tech.tablesaw.plotly.components.Layout.builder().xAxis(tech.tablesaw.plotly.components.Axis.builder().title("Hour of day").build())
					.yAxis(tech.tablesaw.plotly.components.Axis.builder().title("Wait (min)").build()).build();
				lineTrace(v, waits.get(), "hour of day", "mean wait (min)", "Mean wait", CYAN, false);
				lineTrace(v, waits.get(), "hour of day", "highest 95th percentile (min)", "Highest 95th percentile", MAGENTA, false);
				for (int g = 0; g < DashboardData.LOS_FROM_MINUTES.length; g++) {
					lineTrace(v, waits.get(), "hour of day", DashboardData.losLimitColumn(g), DashboardData.losLimitColumn(g),
						ChartStyle.losHex(g + 1), true);
				}
			});
		} else {
			missing(layout, tab, "stations-waits", "Waits per 15 minutes", DashboardData.WAITS_TOTAL);
		}

		Optional<String> summary = extra(DashboardData.STATION_SUMMARY);
		if (summary.isPresent()) {
			layout.row("stations-los", tab)
				.el(Plotly.class, (v, d) -> losBars(v, "LOS A to F per station, whole day (% of boardings)", summary.get(), "station", "los", rows(DashboardData.STATION_SUMMARY)))
				.el(Plotly.class, (v, d) -> losBars(v, "LOS A to F per station, peak hour (% of boardings)", summary.get(), "station", "peakLos", rows(DashboardData.STATION_SUMMARY)));
			layout.row("stations-area-mu", tab).el(Table.class, (v, d) -> {
				v.title = "Waiting area: grade and area per person at the peak";
				v.dataset = summary.get();
				v.show = List.of("station", "areaLos", "requiredArea (m2)", "areaPerPersonAtPeak (m2)");
				v.enableFilter = false;
			}).el(Bar.class, (v, d) -> {
				v.title = "Arrivals (lambda) against the service rate (mu), persons per minute at the peak";
				v.dataset = summary.get();
				v.x = "station";
				v.columns = List.of("arrivals per minute at peak (lambda)", "boardings per minute at peak (achieved mu)",
					"nominal mu per minute");
				v.stacked = false;
			});
		} else {
			missing(layout, tab, "stations-los", "Level of service, waiting area and lambda against mu", DashboardData.STATION_SUMMARY);
		}
	}

	// ---- Riders

	private void riders(Layout layout) {
		String tab = TABS[3];
		Optional<String> sankey = extra(DashboardData.SANKEY);
		if (sankey.isPresent()) {
			layout.row("riders-sankey", tab).el(Sankey.class, (v, d) -> {
				v.title = "Access mode, boarding station, alighting station, egress mode";
				v.height = 9.0;
				v.csv = sankey.get();
			});
		} else {
			missing(layout, tab, "riders-sankey", "Access to egress", DashboardData.SANKEY);
		}

		Optional<String> od = extra(DashboardData.OD_STATIONS);
		Optional<String> geometry = extra(DashboardData.MAP_GEOJSON);
		if (od.isPresent() && geometry.isPresent()) {
			layout.row("riders-flows", tab).el(GenericViz.class, (v, d) -> {
				v.type = "flowmap";
				v.title = "Station-to-station flows (rides a day)";
				v.height = 9.0;
				// the geojson mode of the flow map: the points of the stations, joined by their id
				v.set("boundaries", geometry.get());
				v.set("boundariesJoinCol", "id");
				v.set("metrics", List.of(Map.of("label", "Rides", "dataset", od.get(), "origin", "from",
					"destination", "to", "flow", "rides", "colorScheme", "Viridis")));
			});
		} else {
			missing(layout, tab, "riders-flows", "Station-to-station flows", DashboardData.OD_STATIONS);
		}

		modeBefore(layout, tab, "riders-mode");

		Optional<String> transfers = iteration("cablecar_transfers.csv");
		if (transfers.isPresent()) {
			layout.row("riders-transfers", tab).el(Table.class, (v, d) -> {
				v.title = "Transfers: how riders reach and leave the stations";
				v.dataset = transfers.get();
				v.enableFilter = false;
			});
		} else {
			missing(layout, tab, "riders-transfers", "Transfers", "N.cablecar_transfers.csv");
		}
	}

	/** The mode before the cable car trip over the iterations, as stacked bars. */
	private void modeBefore(Layout layout, String tab, String row) {
		Optional<String> modes = extra(DashboardData.MODE_BEFORE);
		if (modes.isPresent()) {
			List<String> columns = columns(DashboardData.MODE_BEFORE, 1);
			layout.row(row, tab).el(Bar.class, (v, d) -> {
				v.title = "Mode before the cable car, over the iterations (trips)";
				v.dataset = modes.get();
				v.x = "iteration";
				v.columns = columns;
				v.stacked = true;
				v.xAxisName = "Iteration";
				v.yAxisName = "Cable car trips";
			});
		} else {
			missing(layout, tab, row, "Mode before over the iterations", DashboardData.MODE_BEFORE);
		}
	}

	// ---- Operation & costs

	private void operation(Layout layout) {
		String tab = TABS[4];
		Optional<String> heatmap = extra(DashboardData.SECTION_HEATMAP);
		if (heatmap.isPresent()) {
			List<String> hours = columns(DashboardData.SECTION_HEATMAP, 1);
			layout.row("operation-heatmap", tab).el(Heatmap.class, (v, d) -> {
				v.title = "Section load per hour (% of the capacity)";
				v.dataset = heatmap.get();
				v.y = "section";
				v.columns = hours;
				v.xAxisTitle = "Hour";
				v.yAxisTitle = "Section and direction";
				v.showLabels = true;
			});
		} else {
			missing(layout, tab, "operation-heatmap", "Section load per hour", DashboardData.SECTION_HEATMAP);
		}

		Optional<String> lines = extra(DashboardData.LINE_KPIS);
		if (lines.isPresent()) {
			layout.row("operation-load", tab).el(Table.class, (v, d) -> {
				v.title = "Load factor and operation of the lines";
				v.dataset = lines.get();
				v.enableFilter = false;
			});
		} else {
			missing(layout, tab, "operation-load", "Load factor", DashboardData.LINE_KPIS);
		}

		Optional<String> costs = iteration("cablecar_costs.csv");
		if (costs.isPresent()) {
			layout.row("operation-costs", tab).el(Bar.class, (v, d) -> {
				v.title = "Costs per day by component, cable car beside bus";
				v.dataset = costs.get();
				v.x = "line";
				v.columns = List.of("capital", "staff", "maintenance", "insurance", "energy", "overhead");
				v.stacked = true;
				v.yAxisName = "Costs per day";
			}).el(Table.class, (v, d) -> {
				v.title = "Cost per passenger and per passenger-km";
				v.dataset = costs.get();
				v.show = List.of("mode", "line", "total", "passengers", "passengerKm", "costPerPassenger",
					"costPerPassengerKm", "kWhPerPassengerKm", "fareRevenue");
				v.enableFilter = false;
			});
		} else {
			missing(layout, tab, "operation-costs", "Costs", "N.cablecar_costs.csv");
		}

		Optional<String> energy = extra(DashboardData.ENERGY_HOURLY);
		if (energy.isPresent()) {
			layout.row("operation-energy", tab).el(Area.class, (v, d) -> {
				v.title = "Power per hour: drawn and recuperated (kW)";
				v.dataset = energy.get();
				v.x = "hour";
				v.columns = List.of("power drawn (kW)", "power recuperated (kW)");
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
		Optional<String> history = extra(DashboardData.HISTORY);
		if (history.isPresent()) {
			layout.row("convergence-rides-waits", tab).el(Line.class, (v, d) -> {
				v.title = "Rides a day";
				v.dataset = history.get();
				v.x = "iteration";
				v.columns = List.of("rides");
				v.xAxisName = "Iteration";
			}).el(Line.class, (v, d) -> {
				v.title = "Waits (s): mean, and highest 95th percentile of the lines";
				v.dataset = history.get();
				v.x = "iteration";
				v.columns = List.of("waitMean", "waitP95");
				v.xAxisName = "Iteration";
			});
			layout.row("convergence-los", tab).el(Plotly.class,
				(v, d) -> losBars(v, "Share of boardings by level of service, over the iterations (%)", history.get(), "iteration", "los", rows(DashboardData.HISTORY)));
		} else {
			missing(layout, tab, "convergence-rides-waits", "The KPI history", DashboardData.HISTORY);
		}
		modeBefore(layout, tab, "convergence-mode");
	}

	// ---- Setup

	private void setup(Layout layout) {
		String tab = TABS[6];
		Optional<String> setup = extra(DashboardData.SETUP);
		if (setup.isPresent()) {
			layout.row("setup-table", tab).el(Table.class, (v, d) -> {
				v.title = "Technology, windows, profiles, access times, sample size, fare and cost assumptions";
				v.dataset = setup.get();
				v.showAllRows = true;
			});
		} else {
			missing(layout, tab, "setup-table", "Set-up", DashboardData.SETUP);
		}
		layout.row("setup-text", tab).el(TextBlock.class, (v, d) -> {
			v.title = "Where the set-up comes from";
			v.content = "The rows with Specification are the expanded specification of the run (output_cablecar.xml), "
				+ "Config rows are the cable car group and the sample size of the output config, and Costs rows are "
				+ "the effective cost parameters (output_cablecar-costs.xml). Prices are in the currency of the cost file.";
		});
	}

	// ---- helpers

	/** A text block in place of a view whose files the run does not have. */
	private static void missing(Layout layout, String tab, String row, String what, String file) {
		layout.row(row, tab).el(TextBlock.class, (v, d) -> {
			v.title = what;
			v.content = what + " is not available for this run: " + file + " was not written or could not be made.";
		});
	}

	/**
	 * Stacked bars of the six LOS shares in the columns {@code prefix}A to {@code prefix}F, in the colors of the KPI charts.
	 * Plotly applies a color array point by point, so the color is repeated once per row of the file.
	 */
	private static void losBars(Plotly plot, String title, String file, String x, String prefix, int rows) {
		plot.title = title;
		plot.layout = tech.tablesaw.plotly.components.Layout.builder().barMode(BarMode.STACK).build();
		int n = Math.max(1, rows);
		for (int g = 0; g < DashboardData.LOS.length; g++) {
			String[] colors = new String[n];
			java.util.Arrays.fill(colors, ChartStyle.losHex(g));
			double[] sizes = new double[n];
			java.util.Arrays.fill(sizes, 6.0);
			plot.addTrace(BarTrace.builder(Plotly.OBJ_INPUT, Plotly.INPUT).name("LOS " + DashboardData.LOS[g])
					.marker(Marker.builder().color(colors).size(sizes).build()).build(),
				plot.addDataset(file).mapping().x(x).y(prefix + DashboardData.LOS[g]));
		}
	}

	/** The number of data rows of an extra file. */
	private int rows(String extra) {
		return DashboardData.read(files.data().resolve(extra)).size();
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

	/** The header cells of an extra file after the first {@code skip} ones. */
	private List<String> columns(String extra, int skip) {
		List<Map<String, String>> rows = DashboardData.read(files.data().resolve(extra));
		if (rows.isEmpty()) {
			return List.of();
		}
		return new ArrayList<>(rows.getFirst().keySet()).subList(skip, rows.getFirst().size());
	}

	/** The reference to an extra file written by {@link DashboardData}, if it exists. */
	private Optional<String> extra(String name) {
		Path file = files.data().resolve(name);
		return Files.isRegularFile(file) ? Optional.of(files.ref(file)) : Optional.empty();
	}

	/** The reference to a file of the last iteration, if the run has it. */
	private Optional<String> iteration(String name) {
		return files.iterationFile(name).map(files::ref);
	}

	/** The network or schedule for the transit viewer: a gzip copy that {@link DashboardData} made, or the run's own file if it is not zstd. */
	private Optional<String> viewerFile(String base) {
		return extra(base + ".gz").or(() -> run(base).filter(ref -> !ref.endsWith(".zst")));
	}

	/** The reference to a file of the run's own outputs, such as the network, if the run has it. */
	private Optional<String> run(String base) {
		return files.runFile(base).map(files::ref);
	}
}
