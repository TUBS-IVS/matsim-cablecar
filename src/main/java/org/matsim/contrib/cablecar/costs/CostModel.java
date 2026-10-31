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

package org.matsim.contrib.cablecar.costs;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.matsim.api.core.v01.Id;
import org.matsim.api.core.v01.network.Link;
import org.matsim.api.core.v01.network.Network;
import org.matsim.contrib.cablecar.analysis.CablecarOperationAnalysis.SectionHour;
import org.matsim.contrib.cablecar.costs.CablecarEnergyModel.EnergyInputs;
import org.matsim.contrib.cablecar.costs.CablecarEnergyModel.EnergyParameters;
import org.matsim.contrib.cablecar.costs.CablecarEnergyModel.HourEnergy;
import org.matsim.contrib.cablecar.costs.CablecarEnergyModel.SectionHourLoad;
import org.matsim.contrib.cablecar.costs.CostParameters.BusCosts;
import org.matsim.contrib.cablecar.costs.CostParameters.CablecarCosts;
import org.matsim.contrib.cablecar.costs.CostParameters.Component;
import org.matsim.contrib.cablecar.costs.CostParameters.Param;
import org.matsim.contrib.cablecar.costs.CostParameters.Status;
import org.matsim.contrib.cablecar.costs.TransitOperationAnalysis.LineOperation;
import org.matsim.contrib.cablecar.specification.CablecarPresets;
import org.matsim.contrib.cablecar.specification.CablecarSpecification;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Line;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Route;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Section;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Station;
import org.matsim.contrib.cablecar.specification.CablecarSpecification.Technology;
import org.matsim.contrib.cablecar.supply.CablecarIds;
import org.matsim.contrib.cablecar.supply.CablecarValidationException;
import org.matsim.contrib.cablecar.supply.ValidationProblem;
import org.matsim.contrib.cablecar.supply.ValidationProblem.Code;
import org.matsim.pt.transitSchedule.api.Departure;
import org.matsim.pt.transitSchedule.api.TransitLine;
import org.matsim.pt.transitSchedule.api.TransitRoute;
import org.matsim.pt.transitSchedule.api.TransitSchedule;
import org.matsim.vehicles.Vehicles;

/**
 * The daily costs and energy of every transit line (design section 12.2 and 12.4). It observes only: nothing enters the
 * agents' scores. All amounts are USD at the price base of the cost file.
 *
 * <p>The formulas are instance methods that need only the parameters ({@link #cablecar}, {@link #bus}). The scenario-aware
 * constructor reads the specification, the network, the schedule and the transit vehicles once, checks them, and then
 * {@link #compute} turns the operation of an iteration into {@link LineCosts} and the hourly energy of the cable car lines.
 *
 * <p><b>Cable car line.</b> Capital is the sum over the three components of share x capex x AF(i, n) / days, with the capex
 * the all-in capex per km times the line length. Staff is operating hours x stations x staff on duty x cost per hour. Maintenance and
 * insurance are their share of the capex per year over the days. Energy is the signed kWh of the day (a negative hour is net
 * feed-in and a credit) times the electricity price. Overhead is its share of staff, maintenance, insurance and energy. The
 * operating hours are those of the specification: the first departure of the first route to the last departure plus the
 * travel time, over all routes of the line. The hours of the energy model are the clock hours of that span, each over its
 * operating part: an hour that the span covers only partly gets the powers of that part and their energy over that time.
 * The cabins in service of a clock hour are their average over the operating part, from every run of the routes (design
 * sections 7.1 and 12.3), see {@link CablecarInputs#cabinsInService(int)}. An assumption, which the design leaves open: the
 * line runs through its whole span, so in an hour of the span in which no route runs the rope turns without cabins and the
 * stations keep their auxiliaries and their staff.
 *
 * <p><b>Bus line.</b> Fleet is the peak number of vehicles. Capital is fleet x (1 + spare ratio) x (price + charging
 * infrastructure) x AF(i, life) / days; the column "staff" holds the vehicle operations, vehicle-hours x the rate per revenue
 * hour. Maintenance is the revenue miles times the two rates, or the per-vehicle-year and per-km rates of the other set. Energy is
 * litres or kWh per km times the price. Overhead is its share of operations, maintenance and energy. A bus type without
 * the operations rate or without a maintenance set cannot be costed: a line mapped to it is a {@code COSTS} problem.
 *
 * <p><b>Unsourced share.</b> Every cost component rests on a set of parameters: capital on the capex, the shares, the lifetimes
 * and the interest rate, and so on (see docs/costs.md). A component counts as unsourced if any parameter of its set has status
 * {@code unsourced}. The overhead's set is its own share and the sets of the components it is charged on. The unsourced share is the sum of
 * the unsourced components over the total, {@code NaN} for a total of 0 or less.
 */
public final class CostModel {

	private static final Logger LOG = LogManager.getLogger(CostModel.class);

	/** The technology that costs a cable car line without one (design section 7.1). */
	public static final String DEFAULT_TECHNOLOGY = "MDG";
	public static final String CABLECAR_MODE = "cablecar";
	/** The conversion that the US rates per revenue mile need. */
	public static final double KM_PER_MILE = 1.609344;

	private static final double SECONDS_PER_HOUR = 3600.0;
	/** The supply builder's tolerance on the last departure: a departure up to this much after it still runs. */
	private static final double DEPARTURE_TOLERANCE = 1e-9;

	/**
	 * The costs of one line and day.
	 *
	 * @param staff for a bus line the vehicle operations
	 * @param energy signed: a net feed-in is a credit
	 * @param kWh the electric energy of the day, signed; {@code NaN} for a line that burns fuel
	 * @param fareRevenue the line's share of the fares, {@code 0} without a fare
	 * @param unsourcedShare the share of {@code total} that rests on unsourced parameters, see the class comment
	 */
	public record LineCosts(String mode, String lineId, double capital, double staff, double maintenance, double insurance,
			double energy, double overhead, double total, double kWh, double fareRevenue, double unsourcedShare) {
	}

	/** One line with its operation and its costs, as {@link CostWriter} writes it. */
	public record Entry(LineOperation operation, LineCosts costs) {
	}

	/** One clock hour of the energy of one cable car line. */
	public record EnergyRow(String line, HourEnergy hour) {
	}

	/** The costs of an iteration. */
	public record Result(List<Entry> lines, List<EnergyRow> energy) {
	}

	/** The rides and passenger-km of a cable car line, from the ride analysis; they have the scale of the full population. */
	public record Rides(int passengers, double passengerKm) {
	}

	/**
	 * How one route of a cable car line runs, from the specification and the schedule.
	 *
	 * @param firstDeparture the first departure of the route
	 * @param lastDeparture the last departure of the route
	 * @param travelSeconds the arrival offset of the last stop, from the cabin's arrival at the first stop: the first stop's
	 *            dwell and rope coupling and every section after it
	 * @param headwaySeconds the headway of the route
	 */
	public record RouteService(double firstDeparture, double lastDeparture, double travelSeconds, double headwaySeconds) {
	}

	/**
	 * What the cable car formulas need from a line.
	 *
	 * @param technology the technology of the cost file
	 * @param startSeconds the start of operation, the first departure
	 * @param endSeconds the end of operation, the last departure plus the travel time
	 * @param ropeSpeedMps the rope speed
	 * @param routes the routes of the line, for the cabins in service
	 * @param loads the merged section loads, see {@link SectionHourLoad}
	 * @param heights the height difference of every section, the "up" end being the higher
	 */
	public record CablecarInputs(String lineId, String technology, double lineLengthM, int stations, double startSeconds,
			double endSeconds, double ropeSpeedMps, List<RouteService> routes, List<SectionHourLoad> loads, Map<String, Double> heights) {

		public CablecarInputs {
			routes = List.copyOf(routes);
			loads = List.copyOf(loads);
			heights = Map.copyOf(heights);
		}

		/** The operating hours: the span from the start to the end of operation. */
		public double operatingHours() {
			return (endSeconds - startSeconds) / SECONDS_PER_HOUR;
		}

		/** The seconds of the clock hour within the operation, from the start to the end of operation; 0 outside it. */
		public double operatingSeconds(int hour) {
			return Math.max(0, Math.min(endSeconds, (hour + 1) * SECONDS_PER_HOUR) - Math.max(startSeconds, hour * SECONDS_PER_HOUR));
		}

		/**
		 * The cabins in service in the clock hour: the average number of cabins on the line during the operating part of the
		 * hour (design sections 7.1 and 12.3), {@link #cabinSeconds} over {@link #operatingSeconds}. In a steady hour, with a
		 * departure every headway through the hour and for one travel time before it, a route adds its travel time over its
		 * headway, so the two directions of a line at one headway give the round trip over the headway. The hour in which the
		 * line starts fills up and the time after the last departure empties, so the cabins times the operating time add up to
		 * the departures times the travel time. Not a whole number in general; 0 outside the operation.
		 */
		public double cabinsInService(int hour) {
			double operating = operatingSeconds(hour);
			return operating > 0 ? cabinSeconds(hour) / operating : 0;
		}

		/**
		 * The time all runs of the line spend in the operating part of the clock hour, in seconds. A route departs as the
		 * supply builder departs it, at its first departure and then every headway up to its last departure, and each run
		 * lasts from its departure d to d + travel. A route without a positive headway or travel time runs no cabins.
		 */
		public double cabinSeconds(int hour) {
			double from = Math.max(startSeconds, hour * SECONDS_PER_HOUR);
			double to = Math.min(endSeconds, (hour + 1) * SECONDS_PER_HOUR);
			double seconds = 0;
			for (RouteService r : routes) {
				double headway = r.headwaySeconds();
				double travel = r.travelSeconds();
				if (!(to > from) || !(headway > 0) || !(travel > 0)) {
					continue;
				}
				long lastIndex = (long) Math.floor((r.lastDeparture() + DEPARTURE_TOLERANCE - r.firstDeparture()) / headway);
				long lowest = Math.max(0, (long) Math.floor((from - travel - r.firstDeparture()) / headway));
				long highest = Math.min(lastIndex, (long) Math.ceil((to - r.firstDeparture()) / headway));
				for (long k = lowest; k <= highest; k++) {
					double departure = r.firstDeparture() + k * headway;
					seconds += Math.max(0, Math.min(to, departure + travel) - Math.max(from, departure));
				}
			}
			return seconds;
		}

		/** The clock hour of the start. */
		public int firstHour() {
			return (int) Math.floor(startSeconds / SECONDS_PER_HOUR);
		}

		/** The clock hour of the end; the end of an hour belongs to the hour before it. */
		public int lastHour() {
			return Math.max(firstHour(), (int) Math.ceil(endSeconds / SECONDS_PER_HOUR) - 1);
		}
	}

	/** The costs and the hourly energy of one cable car line. */
	public record CablecarResult(LineCosts costs, List<HourEnergy> energy) {
	}

	private record SectionInfo(String id, String from, String to, double lengthM, double heightDifferenceM, String upEnd) {
	}

	private record CablecarLine(Line line, String technology, double ropeSpeedMps, double lengthM, int stations,
			double startSeconds, double endSeconds, List<RouteService> routes, Map<String, SectionInfo> sections) {
	}

	private final CostParameters costs;
	private final double sampleSize;
	private final Map<String, CablecarLine> cablecarLines = new LinkedHashMap<>();
	private final Map<String, BusCosts> busTypeByLine = new HashMap<>();
	private final BusCosts defaultBus;
	private final Map<String, Technology> definitions = new HashMap<>();

	/** A model of the formulas only; {@link #compute} has no lines to work on. */
	public CostModel(CostParameters costs) {
		this.costs = costs;
		this.sampleSize = 1.0;
		this.defaultBus = costs.busType(CostParameters.DEFAULT_BUS_TYPE);
	}

	/**
	 * Reads the scenario once. {@code spec} is {@code null} without a cable car. Throws a {@link CablecarValidationException}
	 * with the code {@code COSTS} if a transit line is mapped to a bus type that lacks labour parameters (the German presets).
	 *
	 * @param sampleSize the share of the population that is simulated; the passengers and the fare revenue of the bus lines
	 *            are scaled with 1 / sampleSize
	 */
	public CostModel(CostParameters costs, CablecarSpecification spec, Network network, TransitSchedule schedule,
			Vehicles transitVehicles, double sampleSize) {
		this.costs = costs;
		this.sampleSize = sampleSize;
		this.defaultBus = costs.busType(CostParameters.DEFAULT_BUS_TYPE);
		List<ValidationProblem> problems = new ArrayList<>();
		Set<String> cablecarTransitLines = new HashSet<>();
		if (spec != null) {
			spec.technologies().forEach(t -> definitions.put(t.id(), t));
			int byTechnology = 0;
			int byDefault = 0;
			int speedFromPreset = 0;
			int speedFromTravelTimes = 0;
			int sectionsWithHeights = 0;
			int sectionsWithoutHeights = 0;
			for (Line line : spec.lines()) {
				cablecarTransitLines.add(CablecarIds.line(line.id()).toString());
				String technology = costTechnology(line);
				if (technology == null) {
					technology = DEFAULT_TECHNOLOGY;
					byDefault++;
					LOG.warn("cable car line {} names no technology (or none with cost parameters), so it is costed as {}"
							+ " (design section 7.1)", line.id(), DEFAULT_TECHNOLOGY);
				} else {
					byTechnology++;
				}
				OptionalSpeed speed = ropeSpeed(spec, line);
				CablecarLine built = build(spec, line, technology, speed, network, schedule);
				if (speed.fromPreset()) {
					speedFromPreset++;
				} else {
					speedFromTravelTimes++;
					LOG.warn("cable car line {} has no rope speed in its technology; the rope speed is taken from its section travel times: {} m/s",
							line.id(), built.ropeSpeedMps());
				}
				for (SectionInfo s : built.sections().values()) {
					if (hasHeights(spec, line, s)) {
						sectionsWithHeights++;
					} else {
						sectionsWithoutHeights++;
					}
				}
				cablecarLines.put(line.id(), built);
			}
			LOG.info("cable car costs: {} lines costed by their own technology, {} by the default {}; rope speed from the technology for {}, from the section travel times for {} lines; "
					+ "height differences from the station heights for {} sections, taken as flat for {} sections",
					byTechnology, byDefault, DEFAULT_TECHNOLOGY, speedFromPreset, speedFromTravelTimes, sectionsWithHeights,
					sectionsWithoutHeights);
		}
		for (TransitLine line : schedule.getTransitLines().values()) {
			if (cablecarTransitLines.contains(line.getId().toString())) {
				continue;
			}
			String vehicleType = vehicleTypeOf(line, transitVehicles);
			BusCosts type = costs.busTypeOfVehicleType(vehicleType);
			busTypeByLine.put(line.getId().toString(), type);
			if (!type.missingLabourParameters().isEmpty()) {
				problems.add(new ValidationProblem(Code.COSTS, "transit line " + line.getId(), "the bus type " + type.id()
						+ " of vehicle type '" + vehicleType + "' lacks " + type.missingLabourParameters()
						+ "; the German presets leave the wages to the scenario, so give them in the cost file (cablecar.costsFile)"));
			}
		}
		if (!problems.isEmpty()) {
			throw new CablecarValidationException(problems);
		}
	}

	// --- formulas ----------------------------------------------------------------------------------------------

	/** AF(i, n) = i / (1 - (1 + i)^-n); 1 / n for a rate of 0. */
	public static double annuityFactor(double interestRate, double years) {
		if (!(years > 0)) {
			throw new IllegalArgumentException("the lifetime must be positive, but is " + years);
		}
		return interestRate == 0 ? 1.0 / years : interestRate / (1 - Math.pow(1 + interestRate, -years));
	}

	/** The capital per year as a share of the capex: the sum over the components of share x AF(i, n). */
	public static double blendedAnnuityFactor(CablecarCosts c, double interestRate) {
		double factor = 0;
		for (Component component : c.components()) {
			factor += component.share().value() * annuityFactor(interestRate, component.lifetimeYears().value());
		}
		return factor;
	}

	/**
	 * The costs and the hourly energy of one cable car line for one day. The capital is the capex per km of the line, cabins
	 * included, so the fleet does not enter; the energy takes the cabins in service of every hour from the routes.
	 */
	public CablecarResult cablecar(CablecarInputs in, double fareRevenue) {
		CablecarCosts c = costs.cablecar(in.technology());
		double days = costs.finance().daysPerYear();
		double capex = c.capexPerKmAllIn().value() * in.lineLengthM() / 1000.0;
		double capital = blendedAnnuityFactor(c, costs.finance().interestRate()) * capex / days;
		double staff = in.operatingHours() * in.stations() * c.stationStaffOnDuty().value() * c.staffCostPerHour().value();
		double maintenance = c.maintenanceShareOfCapexPerYear().value() * capex / days;
		double insurance = c.insuranceShareOfCapexPerYear().value() * capex / days;

		EnergyParameters energyParameters = EnergyParameters.of(costs, in.technology());
		// an hour that the operation covers only partly gets the powers of its operating part, and the energy of that time
		Map<Integer, Double> cabins = new HashMap<>();
		Map<Integer, Double> operating = new HashMap<>();
		for (int hour = in.firstHour(); hour <= in.lastHour(); hour++) {
			cabins.put(hour, in.cabinsInService(hour));
			operating.put(hour, in.operatingSeconds(hour));
		}
		List<HourEnergy> hours = CablecarEnergyModel.perHour(new EnergyInputs(in.lineLengthM(), in.stations(), cabins, operating,
				in.ropeSpeedMps(), in.loads(), in.heights(), in.firstHour(), in.lastHour()), energyParameters);
		double kWh = hours.stream().mapToDouble(HourEnergy::kWh).sum();
		double energy = kWh * c.electricityPricePerKWh().value();
		double overhead = c.overheadShareOfDirectCosts().value() * (staff + maintenance + insurance + energy);

		boolean capitalUnsourced = unsourced(costs.finance().status(), c.capexPerKmAllIn(), c.structuresShare(),
				c.electromechanicalShare(), c.vehiclesAndRopesShare(), c.structuresLifetimeYears(),
				c.electromechanicalLifetimeYears(), c.vehiclesAndRopesLifetimeYears());
		boolean staffUnsourced = unsourced(c.stationStaffOnDuty(), c.staffCostPerHour());
		boolean maintenanceUnsourced = unsourced(c.capexPerKmAllIn(), c.maintenanceShareOfCapexPerYear());
		boolean insuranceUnsourced = unsourced(c.capexPerKmAllIn(), c.insuranceShareOfCapexPerYear());
		List<Param> energyParams = new ArrayList<>(List.of(c.electricityPricePerKWh()));
		c.energyParameters().forEach(name -> energyParams.add(c.param(name)));
		boolean energyUnsourced = unsourced(energyParams);
		boolean overheadUnsourced = unsourced(c.overheadShareOfDirectCosts()) || staffUnsourced || maintenanceUnsourced
				|| insuranceUnsourced || energyUnsourced;
		double total = capital + staff + maintenance + insurance + energy + overhead;
		double unsourcedAmount = (capitalUnsourced ? capital : 0) + (staffUnsourced ? staff : 0)
				+ (maintenanceUnsourced ? maintenance : 0) + (insuranceUnsourced ? insurance : 0)
				+ (energyUnsourced ? energy : 0) + (overheadUnsourced ? overhead : 0);
		return new CablecarResult(new LineCosts(CABLECAR_MODE, in.lineId(), capital, staff, maintenance, insurance, energy, overhead,
				total, kWh, fareRevenue, share(unsourcedAmount, total)), hours);
	}

	/** The costs of one bus line (or any other transit line) and day. */
	public LineCosts bus(LineOperation op, BusCosts type, double fareRevenue) {
		if (!type.missingLabourParameters().isEmpty()) {
			throw new CablecarValidationException(List.of(new ValidationProblem(Code.COSTS, "transit line " + op.lineId(),
					"the bus type " + type.id() + " lacks " + type.missingLabourParameters())));
		}
		double days = costs.finance().daysPerYear();
		double fleet = op.peakVehicles() * (1 + type.spareRatio().value());
		double charging = type.has(CostParameters.CHARGING_INFRASTRUCTURE_PER_BUS) ? type.chargingInfrastructurePerBus().value() : 0;
		double capital = fleet * (type.purchasePrice().value() + charging)
				* annuityFactor(costs.finance().interestRate(), type.vehicleLifetimeYears().value()) / days;
		double operations = op.vehicleHours() * type.vehicleOperationsPerRevenueHour().value();
		double maintenance;
		List<Param> maintenanceParams = new ArrayList<>();
		if (type.hasMaintenancePerRevenueMile()) {
			maintenance = op.vehicleKm() / KM_PER_MILE
					* (type.vehicleMaintenancePerRevenueMile().value() + type.facilityMaintenancePerRevenueMile().value());
			maintenanceParams.add(type.vehicleMaintenancePerRevenueMile());
			maintenanceParams.add(type.facilityMaintenancePerRevenueMile());
		} else {
			maintenance = fleet * type.maintenancePerVehicleYear().value() / days
					+ op.vehicleKm() * type.maintenancePerVehicleKm().value();
			maintenanceParams.add(type.maintenancePerVehicleYear());
			maintenanceParams.add(type.maintenancePerVehicleKm());
		}
		double energy;
		double kWh;
		List<Param> energyParams = new ArrayList<>();
		if (type.isDiesel()) {
			energy = op.vehicleKm() * type.fuelLitresPer100km().value() / 100.0 * type.fuelPricePerLitre().value();
			kWh = Double.NaN;
			energyParams.add(type.fuelLitresPer100km());
			energyParams.add(type.fuelPricePerLitre());
		} else {
			kWh = op.vehicleKm() * type.kwhPerKm().value();
			energy = kWh * type.electricityPricePerKWh().value();
			energyParams.add(type.kwhPerKm());
			energyParams.add(type.electricityPricePerKWh());
		}
		double overhead = type.overheadShareOfDirectCosts().value() * (operations + maintenance + energy);
		double total = capital + operations + maintenance + energy + overhead;

		List<Param> capitalParams = new ArrayList<>(List.of(type.purchasePrice(), type.vehicleLifetimeYears(), type.spareRatio()));
		if (type.has(CostParameters.CHARGING_INFRASTRUCTURE_PER_BUS)) {
			capitalParams.add(type.chargingInfrastructurePerBus());
		}
		boolean capitalUnsourced = costs.finance().status() == Status.UNSOURCED || unsourced(capitalParams);
		boolean operationsUnsourced = unsourced(type.vehicleOperationsPerRevenueHour());
		boolean maintenanceUnsourced = unsourced(maintenanceParams);
		if (!type.hasMaintenancePerRevenueMile()) {
			maintenanceUnsourced |= unsourced(type.spareRatio());
		}
		boolean energyUnsourced = unsourced(energyParams);
		boolean overheadUnsourced = unsourced(type.overheadShareOfDirectCosts()) || operationsUnsourced
				|| maintenanceUnsourced || energyUnsourced;
		double unsourcedAmount = (capitalUnsourced ? capital : 0) + (operationsUnsourced ? operations : 0)
				+ (maintenanceUnsourced ? maintenance : 0) + (energyUnsourced ? energy : 0) + (overheadUnsourced ? overhead : 0);
		return new LineCosts(op.mode(), op.lineId(), capital, operations, maintenance, 0, energy, overhead, total, kWh,
				fareRevenue, share(unsourcedAmount, total));
	}

	private static boolean unsourced(Status financeStatus, Param... params) {
		return financeStatus == Status.UNSOURCED || unsourced(params);
	}

	private static boolean unsourced(Param... params) {
		return unsourced(List.of(params));
	}

	private static boolean unsourced(List<Param> params) {
		return params.stream().anyMatch(p -> p.status() == Status.UNSOURCED);
	}

	private static double share(double part, double total) {
		return total > 0 ? part / total : Double.NaN;
	}

	// --- the iteration -----------------------------------------------------------------------------------------

	/**
	 * The costs of every cable car line of the specification and of every other transit line that ran.
	 *
	 * @param operations the operation of the transit lines, from {@link TransitOperationAnalysis}
	 * @param cablecarRides the rides and passenger-km of the cable car lines by specification line id
	 * @param sectionHours the section loads of the cable car routes, from the operation analysis
	 * @param revenueByTransitLine the fare revenue by transit line id, from the fare handler; empty without a fare
	 */
	public Result compute(List<LineOperation> operations, Map<String, Rides> cablecarRides, List<SectionHour> sectionHours,
			Map<String, Double> revenueByTransitLine) {
		Map<String, LineOperation> byLine = new HashMap<>();
		operations.forEach(op -> byLine.put(op.lineId(), op));
		List<Entry> entries = new ArrayList<>();
		List<EnergyRow> energyRows = new ArrayList<>();
		Set<String> cablecarTransitLines = new HashSet<>();
		double scale = 1.0 / sampleSize;
		for (CablecarLine built : cablecarLines.values()) {
			String transitLine = CablecarIds.line(built.line().id()).toString();
			cablecarTransitLines.add(transitLine);
			LineOperation ran = byLine.get(transitLine);
			Rides rides = cablecarRides.getOrDefault(built.line().id(), new Rides(0, 0));
			LineOperation shown = new LineOperation(CABLECAR_MODE, built.line().id(), ran == null ? 0 : ran.vehicleKm(),
					ran == null ? 0 : ran.vehicleHours(), ran == null ? 0 : ran.peakVehicles(), rides.passengers(),
					rides.passengerKm());
			double revenue = revenueByTransitLine.getOrDefault(transitLine, 0.0) * scale;
			CablecarInputs inputs = inputs(built, sectionHours);
			CablecarResult result = cablecar(inputs, revenue);
			entries.add(new Entry(shown, result.costs()));
			result.energy().forEach(h -> energyRows.add(new EnergyRow(built.line().id(), h)));
		}
		for (LineOperation op : operations) {
			if (cablecarTransitLines.contains(op.lineId())) {
				continue;
			}
			BusCosts type = busTypeByLine.getOrDefault(op.lineId(), defaultBus);
			LineOperation scaled = new LineOperation(op.mode(), op.lineId(), op.vehicleKm(), op.vehicleHours(),
					op.peakVehicles(), (int) Math.round(op.passengers() * scale), op.passengerKm() * scale);
			entries.add(new Entry(scaled, bus(scaled, type, revenueByTransitLine.getOrDefault(op.lineId(), 0.0) * scale)));
		}
		return new Result(entries, energyRows);
	}

	/** The line's section loads: both directions of a section in one load, "up" being towards the higher end. */
	private CablecarInputs inputs(CablecarLine built, List<SectionHour> sectionHours) {
		Map<String, double[]> merged = new TreeMap<>();
		for (SectionHour s : sectionHours) {
			if (!s.lineId().equals(built.line().id())) {
				continue;
			}
			SectionInfo info = built.sections().get(s.sectionId());
			if (info == null) {
				continue;
			}
			double[] flows = merged.computeIfAbsent(s.sectionId() + "\t" + s.hour(), k -> new double[2]);
			flows[s.toStation().equals(info.upEnd()) ? 0 : 1] += s.passengers();
		}
		List<SectionHourLoad> loads = new ArrayList<>();
		merged.forEach((key, flows) -> {
			String[] parts = key.split("\t");
			loads.add(new SectionHourLoad(parts[0], Integer.parseInt(parts[1]), flows[0], flows[1],
					built.sections().get(parts[0]).lengthM()));
		});
		Map<String, Double> heights = new HashMap<>();
		built.sections().forEach((id, info) -> heights.put(id, info.heightDifferenceM()));
		return new CablecarInputs(built.line().id(), built.technology(), built.lengthM(), built.stations(),
				built.startSeconds(), built.endSeconds(), built.ropeSpeedMps(), built.routes(), loads, heights);
	}

	// --- the scenario ------------------------------------------------------------------------------------------

	/** The technology of the line, or the first one down its {@code basedOn} chain that the cost file knows; null if none. */
	private String costTechnology(Line line) {
		Optional<String> technology = line.technology();
		for (int depth = 0; technology.isPresent() && depth < 20; depth++) {
			String id = technology.get();
			if (costs.hasCablecar(id, costs.cablecarPriceLevel())) {
				return id;
			}
			technology = technologyDefinition(id).flatMap(Technology::basedOn);
		}
		return null;
	}

	private Optional<Technology> technologyDefinition(String id) {
		Technology t = definitions.get(id);
		return t == null ? Optional.ofNullable(CablecarPresets.builtIns().get(id)) : Optional.of(t);
	}

	private record OptionalSpeed(double mps, boolean fromPreset) {
	}

	/** The rope speed of the technology chain, else the distance over the travel time of the line's sections. */
	private OptionalSpeed ropeSpeed(CablecarSpecification spec, Line line) {
		Optional<String> technology = line.technology();
		for (int depth = 0; technology.isPresent() && depth < 20; depth++) {
			Optional<Technology> t = technologyDefinition(technology.get());
			if (t.isEmpty()) {
				break;
			}
			if (t.get().ropeSpeedMps().isPresent()) {
				return new OptionalSpeed(t.get().ropeSpeedMps().getAsDouble(), true);
			}
			technology = t.get().basedOn();
		}
		return new OptionalSpeed(Double.NaN, false);
	}

	private CablecarLine build(CablecarSpecification spec, Line line, String technology, OptionalSpeed speed, Network network,
			TransitSchedule schedule) {
		Map<String, SectionInfo> sections = new LinkedHashMap<>();
		Set<String> stations = new TreeSet<>();
		List<RouteService> routes = new ArrayList<>();
		double firstDeparture = Double.POSITIVE_INFINITY;
		double end = Double.NEGATIVE_INFINITY;
		TransitLine transitLine = schedule.getTransitLines().get(CablecarIds.line(line.id()));
		for (Route route : line.routes()) {
			firstDeparture = Math.min(firstDeparture, route.firstDeparture());
			TransitRoute transitRoute = transitLine == null ? null : transitLine.getRoutes().get(CablecarIds.route(route.id()));
			double travel = transitRoute == null || transitRoute.getStops().isEmpty() ? 0
					: transitRoute.getStops().getLast().getArrivalOffset().orElse(0);
			end = Math.max(end, route.lastDeparture() + travel);
			routes.add(new RouteService(route.firstDeparture(), route.lastDeparture(), travel, route.headwaySeconds()));
			for (int k = 0; k < route.stops().size(); k++) {
				stations.add(route.stops().get(k).stationId());
				if (k + 1 < route.stops().size()) {
					String a = route.stops().get(k).stationId();
					String b = route.stops().get(k + 1).stationId();
					Section section = section(line, a, b);
					if (!sections.containsKey(section.id())) {
						Link link = network.getLinks().get(CablecarIds.link(route.id(), k + 1));
						if (link == null) {
							throw new IllegalStateException("network has no link " + CablecarIds.link(route.id(), k + 1)
									+ " for the section " + section.id() + " of line " + line.id());
						}
						sections.put(section.id(), sectionInfo(spec, section, link.getLength()));
					}
				}
			}
		}
		double length = sections.values().stream().mapToDouble(SectionInfo::lengthM).sum();
		double speedMps = speed.mps();
		if (!speed.fromPreset()) {
			double seconds = 0;
			for (Section s : line.sections()) {
				SectionInfo info = sections.get(s.id());
				if (info != null) {
					seconds += s.travelTimeSeconds();
				}
			}
			speedMps = seconds > 0 ? length / seconds : Double.NaN;
		}
		if (!(speedMps > 0)) {
			throw new IllegalStateException("cannot find a rope speed for line " + line.id());
		}
		if (!Double.isFinite(firstDeparture)) {
			firstDeparture = 0;
			end = 0;
		}
		return new CablecarLine(line, technology, speedMps, length, stations.size(), firstDeparture, end, routes, sections);
	}

	private static Section section(Line line, String a, String b) {
		return line.sections().stream()
				.filter(s -> s.fromStation().equals(a) && s.toStation().equals(b) || s.fromStation().equals(b) && s.toStation().equals(a))
				.findFirst()
				.orElseThrow(() -> new IllegalStateException("line " + line.id() + " has no section between " + a + " and " + b));
	}

	/** Height difference from the heights {@code z} of the two stations, else flat; "up" is the higher end, {@code to} if equal. */
	private static SectionInfo sectionInfo(CablecarSpecification spec, Section section, double lengthM) {
		Station from = spec.station(section.fromStation());
		Station to = spec.station(section.toStation());
		if (from.z().isPresent() && to.z().isPresent()) {
			double dz = to.z().getAsDouble() - from.z().getAsDouble();
			return new SectionInfo(section.id(), section.fromStation(), section.toStation(), lengthM, Math.abs(dz),
					dz >= 0 ? section.toStation() : section.fromStation());
		}
		return new SectionInfo(section.id(), section.fromStation(), section.toStation(), lengthM, 0.0, section.toStation());
	}

	private static boolean hasHeights(CablecarSpecification spec, Line line, SectionInfo section) {
		return spec.station(section.from()).z().isPresent() && spec.station(section.to()).z().isPresent();
	}

	/** The vehicle type of the first departure of the line that has a known vehicle; "(none)" if there is none. */
	private static String vehicleTypeOf(TransitLine line, Vehicles vehicles) {
		for (TransitRoute route : line.getRoutes().values()) {
			for (Departure departure : route.getDepartures().values()) {
				var vehicle = vehicles.getVehicles().get(departure.getVehicleId());
				if (vehicle != null) {
					Id<?> type = vehicle.getType().getId();
					return type.toString();
				}
			}
		}
		return "(none)";
	}
}
