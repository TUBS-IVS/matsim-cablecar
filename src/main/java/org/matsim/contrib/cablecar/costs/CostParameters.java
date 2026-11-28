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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * The cost parameters of design section 12: one currency and price base, the finance rate, the cable car parameters per
 * technology and price level, and the parameters per bus type. Every value is a {@link Param} with unit, status and source.
 * Read by {@link CostParametersReader}. The parameters are immutable; the object also counts the lookups of bus types by
 * mapping and by default (see {@link #busTypeOfVehicleType(String)}), so it is not a pure value.
 * <p>
 * The parameter names are the constants of this class. {@link #REQUIRED_CABLECAR} and {@link #REQUIRED_BUS} are the names
 * every block of the file must give. A {@code cablecar} block must also give the inputs of its energy mode
 * ({@link #cablecarEnergyParameters}); the other names (the inputs of the other energy modes, the bus labour and the bus energy
 * alternatives) are optional, and a user of them checks {@link CablecarCosts#has(String)} or {@link BusCosts#has(String)}.
 */
public final class CostParameters {

	private static final Logger LOG = LogManager.getLogger(CostParameters.class);

	// cable car, capital, staff, maintenance, insurance, overhead and energy price (design section 12.2)
	public static final String CAPEX_PER_KM_ALL_IN = "capexPerKmAllIn";
	public static final String STRUCTURES_SHARE = "structuresShare";
	public static final String STRUCTURES_LIFETIME_YEARS = "structuresLifetimeYears";
	public static final String ELECTROMECHANICAL_SHARE = "electromechanicalShare";
	public static final String ELECTROMECHANICAL_LIFETIME_YEARS = "electromechanicalLifetimeYears";
	public static final String VEHICLES_AND_ROPES_SHARE = "vehiclesAndRopesShare";
	public static final String VEHICLES_AND_ROPES_LIFETIME_YEARS = "vehiclesAndRopesLifetimeYears";
	public static final String STATION_STAFF_ON_DUTY = "stationStaffOnDuty";
	public static final String STAFF_COST_PER_HOUR = "staffCostPerHour";
	public static final String MAINTENANCE_SHARE_OF_CAPEX_PER_YEAR = "maintenanceShareOfCapexPerYear";
	public static final String INSURANCE_SHARE_OF_CAPEX_PER_YEAR = "insuranceShareOfCapexPerYear";
	public static final String OVERHEAD_SHARE_OF_DIRECT_COSTS = "overheadShareOfDirectCosts";
	public static final String ELECTRICITY_PRICE_PER_KWH = "electricityPricePerKWh";
	public static final String CABIN_PRICE = "cabinPrice";
	public static final String REFERENCE_CABINS_PER_KM = "referenceCabinsPerKm";
	public static final String CABIN_SPARE_RATIO = "cabinSpareRatio";
	public static final String CABIN_LIFETIME_YEARS = "cabinLifetimeYears";
	public static final String CABIN_MAINTENANCE_SHARE_OF_PRICE_PER_YEAR = "cabinMaintenanceShareOfPricePerYear";

	// cable car, inputs of the energy model (design section 12.3); a block needs those of its energy mode (cablecarEnergyParameters);
	// the calibration factor is set by the energy model (Task 32)
	public static final String ROLLING_RESISTANCE_BASE = "rollingResistanceBase";
	public static final String ROLLING_RESISTANCE_PER_MPS = "rollingResistancePerMps";
	public static final String DRIVE_EFFICIENCY = "driveEfficiency";
	public static final String AIR_DRAG_SHARE_OF_ROLLING = "airDragShareOfRolling";
	public static final String PAX_MASS_KG = "paxMassKg";
	public static final String CABIN_MASS_KG = "cabinMassKg";
	public static final String ROPE_MASS_KG_PER_M = "ropeMassKgPerM";
	public static final String STATION_AUX_KW = "stationAuxKw";
	public static final String REGEN_EFFICIENCY = "regenEfficiency";
	public static final String KWH_PER_CABIN_HOUR = "kwhPerCabinHour";
	public static final String KW_PER_KM_OF_LINE = "kwPerKmOfLine";
	public static final String CALIBRATION_FACTOR = "calibrationFactor";

	// bus (design section 12.4)
	public static final String PURCHASE_PRICE = "purchasePrice";
	public static final String CHARGING_INFRASTRUCTURE_PER_BUS = "chargingInfrastructurePerBus";
	public static final String VEHICLE_LIFETIME_YEARS = "vehicleLifetimeYears";
	public static final String SPARE_RATIO = "spareRatio";
	public static final String VEHICLE_OPERATIONS_PER_REVENUE_HOUR = "vehicleOperationsPerRevenueHour";
	public static final String VEHICLE_MAINTENANCE_PER_REVENUE_MILE = "vehicleMaintenancePerRevenueMile";
	public static final String FACILITY_MAINTENANCE_PER_REVENUE_MILE = "facilityMaintenancePerRevenueMile";
	public static final String MAINTENANCE_PER_VEHICLE_YEAR = "maintenancePerVehicleYear";
	public static final String MAINTENANCE_PER_VEHICLE_KM = "maintenancePerVehicleKm";
	public static final String FUEL_LITRES_PER_100_KM = "fuelLitresPer100km";
	public static final String FUEL_PRICE_PER_LITRE = "fuelPricePerLitre";
	public static final String KWH_PER_KM = "kwhPerKm";

	/**
	 * The optional attribute of a {@code cablecar} block that selects the energy model of the technology (design section 12.3):
	 * {@code physics} (the default), {@code perCabinHour} or {@code kwPerKm}, see {@link CablecarEnergyModel.Mode}.
	 */
	public static final String ENERGY_MODE = "energyMode";
	/** The optional attribute of a {@code cablecar} block that switches regeneration on: {@code true} or {@code false} (the default). */
	public static final String REGENERATION = "regeneration";

	/**
	 * The default bus type of a transit line whose vehicle type no {@code lineType} maps (design section 12.4), when the
	 * {@code scenario} element names no {@code defaultBusType}. Only a fallback: the live default is {@link #defaultBusType()}, the
	 * cost file's.
	 */
	public static final String DEFAULT_BUS_TYPE = "diesel40ft_US";

	/**
	 * The names every {@code cablecar} block must give, whatever its energy mode; the energy model needs more, see
	 * {@link #cablecarEnergyParameters}.
	 */
	public static final Set<String> REQUIRED_CABLECAR = Set.of(CAPEX_PER_KM_ALL_IN, STRUCTURES_SHARE, STRUCTURES_LIFETIME_YEARS,
			ELECTROMECHANICAL_SHARE, ELECTROMECHANICAL_LIFETIME_YEARS, VEHICLES_AND_ROPES_SHARE, VEHICLES_AND_ROPES_LIFETIME_YEARS,
			STATION_STAFF_ON_DUTY, STAFF_COST_PER_HOUR, MAINTENANCE_SHARE_OF_CAPEX_PER_YEAR, INSURANCE_SHARE_OF_CAPEX_PER_YEAR,
			OVERHEAD_SHARE_OF_DIRECT_COSTS, ELECTRICITY_PRICE_PER_KWH, CABIN_PRICE, REFERENCE_CABINS_PER_KM, CABIN_SPARE_RATIO,
			CABIN_LIFETIME_YEARS, CABIN_MAINTENANCE_SHARE_OF_PRICE_PER_YEAR);

	/** The inputs of the physics energy model, without regeneration (design section 12.3). */
	public static final List<String> PHYSICS_INPUTS = List.of(ROLLING_RESISTANCE_BASE, ROLLING_RESISTANCE_PER_MPS, DRIVE_EFFICIENCY,
			AIR_DRAG_SHARE_OF_ROLLING, PAX_MASS_KG, CABIN_MASS_KG, ROPE_MASS_KG_PER_M, STATION_AUX_KW, CALIBRATION_FACTOR);

	/**
	 * The parameters the energy model of a {@code cablecar} block needs, besides the electricity price: the physics inputs, with
	 * {@link #REGEN_EFFICIENCY} if regeneration is on; {@link #KWH_PER_CABIN_HOUR} for {@code perCabinHour}; {@link #KW_PER_KM_OF_LINE}
	 * for {@code kwPerKm}. The reader requires them; the energy model and the unsourced share use these and no others.
	 */
	public static List<String> cablecarEnergyParameters(CablecarEnergyModel.Mode mode, boolean regeneration) {
		return switch (mode) {
			case PHYSICS -> {
				List<String> names = new ArrayList<>(PHYSICS_INPUTS);
				if (regeneration) {
					names.add(REGEN_EFFICIENCY);
				}
				yield List.copyOf(names);
			}
			case PER_CABIN_HOUR -> List.of(KWH_PER_CABIN_HOUR);
			case KW_PER_KM -> List.of(KW_PER_KM_OF_LINE);
		};
	}

	/**
	 * The names every {@code busType} block must give. A bus type also gives one complete energy set ({@link #ENERGY_SETS}),
	 * and at most one maintenance set ({@link #MAINTENANCE_SETS}); the maintenance and the operations rate are labour
	 * ({@link #LABOUR_PARAMETERS}) and optional.
	 */
	public static final Set<String> REQUIRED_BUS = Set.of(PURCHASE_PRICE, VEHICLE_LIFETIME_YEARS, SPARE_RATIO,
			OVERHEAD_SHARE_OF_DIRECT_COSTS);

	/**
	 * The labour of a bus type, which the German presets leave out because labour is never converted from Germany (design
	 * section 12.1): {@link #VEHICLE_OPERATIONS_PER_REVENUE_HOUR} and one maintenance set. A scenario that maps a transit
	 * line to such a type supplies them in its own cost file; {@link BusCosts#missingLabourParameters()} tells what is missing.
	 */
	public static final Set<String> LABOUR_PARAMETERS = Set.of(VEHICLE_OPERATIONS_PER_REVENUE_HOUR);

	/** Every name a {@code cablecar} block may give; a typo is a COSTS problem. */
	public static final Set<String> KNOWN_CABLECAR;

	/** Every name a {@code busType} block may give; a typo is a COSTS problem. */
	public static final Set<String> KNOWN_BUS;

	static {
		Set<String> cablecar = new TreeSet<>(REQUIRED_CABLECAR);
		cablecar.addAll(List.of(ROLLING_RESISTANCE_BASE, ROLLING_RESISTANCE_PER_MPS, DRIVE_EFFICIENCY, AIR_DRAG_SHARE_OF_ROLLING,
				PAX_MASS_KG, CABIN_MASS_KG, ROPE_MASS_KG_PER_M, STATION_AUX_KW, REGEN_EFFICIENCY, KWH_PER_CABIN_HOUR, KW_PER_KM_OF_LINE,
				CALIBRATION_FACTOR));
		KNOWN_CABLECAR = Set.copyOf(cablecar);
		Set<String> bus = new TreeSet<>(REQUIRED_BUS);
		bus.addAll(List.of(CHARGING_INFRASTRUCTURE_PER_BUS, VEHICLE_OPERATIONS_PER_REVENUE_HOUR, VEHICLE_MAINTENANCE_PER_REVENUE_MILE,
				FACILITY_MAINTENANCE_PER_REVENUE_MILE, MAINTENANCE_PER_VEHICLE_YEAR, MAINTENANCE_PER_VEHICLE_KM, FUEL_LITRES_PER_100_KM,
				FUEL_PRICE_PER_LITRE, KWH_PER_KM, ELECTRICITY_PRICE_PER_KWH));
		KNOWN_BUS = Set.copyOf(bus);
	}

	/** The alternatives for the bus maintenance (a bus type gives none or one): US rates per revenue mile, or German rates per vehicle-year and vehicle-km. */
	public static final List<List<String>> MAINTENANCE_SETS = List.of(
			List.of(VEHICLE_MAINTENANCE_PER_REVENUE_MILE, FACILITY_MAINTENANCE_PER_REVENUE_MILE),
			List.of(MAINTENANCE_PER_VEHICLE_YEAR, MAINTENANCE_PER_VEHICLE_KM));

	/** The alternatives for the bus energy: diesel, or battery. */
	public static final List<List<String>> ENERGY_SETS = List.of(List.of(FUEL_LITRES_PER_100_KM, FUEL_PRICE_PER_LITRE),
			List.of(KWH_PER_KM, ELECTRICITY_PRICE_PER_KWH));

	/** How well a value is backed, design section 12.1. */
	public enum Status {
		/** Read from a source. */
		SOURCED,
		/** Computed from sourced values, or a judgement based on them. */
		DERIVED,
		/** No source; the source text says so. */
		UNSOURCED;

		/** The word of the file, for example {@code derived}. */
		public String id() {
			return name().toLowerCase(Locale.ROOT);
		}

		/** The status of a word of the file, or empty. */
		public static Optional<Status> parse(String id) {
			for (Status s : values()) {
				if (s.id().equals(id)) {
					return Optional.of(s);
				}
			}
			return Optional.empty();
		}
	}

	/** The two price levels of the cable car (design section 12.1). */
	public enum PriceLevel {
		/** European project values. */
		EU,
		/** US projects and operations. */
		US
	}

	/**
	 * One parameter with its provenance.
	 *
	 * @param value the value, in the currency and price base of the file
	 * @param unit the unit, for example {@code USD/km}
	 * @param status how well the value is backed
	 * @param source where it comes from, or why it has none
	 */
	public record Param(double value, String unit, Status status, String source) {
	}

	/**
	 * The finance parameters.
	 *
	 * @param interestRate the real interest rate of the annuity, for cable car and bus alike
	 * @param daysPerYear the days that annual amounts are divided by
	 * @param status the status of the interest rate
	 * @param source the source of the interest rate
	 */
	public record Finance(double interestRate, int daysPerYear, Status status, String source) {
	}

	/** One capital component of a cable car: its share of the capex and its lifetime. */
	public record Component(String name, Param share, Param lifetimeYears) {
	}

	/**
	 * The parameters of one technology at one price level.
	 *
	 * @param energyMode the energy model of the technology, the attribute {@value #ENERGY_MODE}
	 * @param regeneration whether a downhill-heavy hour feeds power back, the attribute {@value #REGENERATION}
	 */
	public record CablecarCosts(String technology, PriceLevel level, Map<String, Param> params, CablecarEnergyModel.Mode energyMode,
			boolean regeneration) {

		public CablecarCosts {
			params = Map.copyOf(params);
		}

		/** The parameter of that name, or an exception that names the technology, the level and the parameter. */
		public Param param(String name) {
			Param p = params.get(name);
			if (p == null) {
				throw new IllegalArgumentException("cable car " + technology + "/" + level + " has no cost parameter '" + name + "'");
			}
			return p;
		}

		/** The parameters the energy model of this block needs besides the electricity price, see {@link CostParameters#cablecarEnergyParameters}. */
		public List<String> energyParameters() {
			return cablecarEnergyParameters(energyMode, regeneration);
		}

		public boolean has(String name) {
			return params.containsKey(name);
		}

		public Param capexPerKmAllIn() {
			return param(CAPEX_PER_KM_ALL_IN);
		}

		public Param structuresShare() {
			return param(STRUCTURES_SHARE);
		}

		public Param electromechanicalShare() {
			return param(ELECTROMECHANICAL_SHARE);
		}

		public Param vehiclesAndRopesShare() {
			return param(VEHICLES_AND_ROPES_SHARE);
		}

		public Param structuresLifetimeYears() {
			return param(STRUCTURES_LIFETIME_YEARS);
		}

		public Param electromechanicalLifetimeYears() {
			return param(ELECTROMECHANICAL_LIFETIME_YEARS);
		}

		public Param vehiclesAndRopesLifetimeYears() {
			return param(VEHICLES_AND_ROPES_LIFETIME_YEARS);
		}

		/** USD per cabin. */
		public Param cabinPrice() {
			return param(CABIN_PRICE);
		}

		/** Installed cabins per km of line that the all-in capex already holds. */
		public Param referenceCabinsPerKm() {
			return param(REFERENCE_CABINS_PER_KM);
		}

		/** Share of the cabins in service that is added as spare cabins. */
		public Param cabinSpareRatio() {
			return param(CABIN_SPARE_RATIO);
		}

		/** Years. */
		public Param cabinLifetimeYears() {
			return param(CABIN_LIFETIME_YEARS);
		}

		/** Share of the cabin price per year. */
		public Param cabinMaintenanceShareOfPricePerYear() {
			return param(CABIN_MAINTENANCE_SHARE_OF_PRICE_PER_YEAR);
		}

		// inputs of the energy model (design section 12.3); which of them a block needs depends on its energy mode

		public Param rollingResistanceBase() {
			return param(ROLLING_RESISTANCE_BASE);
		}

		public Param rollingResistancePerMps() {
			return param(ROLLING_RESISTANCE_PER_MPS);
		}

		public Param driveEfficiency() {
			return param(DRIVE_EFFICIENCY);
		}

		public Param airDragShareOfRolling() {
			return param(AIR_DRAG_SHARE_OF_ROLLING);
		}

		public Param paxMassKg() {
			return param(PAX_MASS_KG);
		}

		public Param cabinMassKg() {
			return param(CABIN_MASS_KG);
		}

		public Param ropeMassKgPerM() {
			return param(ROPE_MASS_KG_PER_M);
		}

		public Param stationAuxKw() {
			return param(STATION_AUX_KW);
		}

		public Param regenEfficiency() {
			return param(REGEN_EFFICIENCY);
		}

		public Param kwhPerCabinHour() {
			return param(KWH_PER_CABIN_HOUR);
		}

		public Param kwPerKmOfLine() {
			return param(KW_PER_KM_OF_LINE);
		}

		/** The factor that makes the physics model reproduce the anchor line of the technology (design section 12.3). */
		public Param calibrationFactor() {
			return param(CALIBRATION_FACTOR);
		}

		public Param stationStaffOnDuty() {
			return param(STATION_STAFF_ON_DUTY);
		}

		public Param staffCostPerHour() {
			return param(STAFF_COST_PER_HOUR);
		}

		public Param maintenanceShareOfCapexPerYear() {
			return param(MAINTENANCE_SHARE_OF_CAPEX_PER_YEAR);
		}

		public Param insuranceShareOfCapexPerYear() {
			return param(INSURANCE_SHARE_OF_CAPEX_PER_YEAR);
		}

		public Param overheadShareOfDirectCosts() {
			return param(OVERHEAD_SHARE_OF_DIRECT_COSTS);
		}

		public Param electricityPricePerKWh() {
			return param(ELECTRICITY_PRICE_PER_KWH);
		}

		/** The three capital components: structures, electromechanics, cabins and ropes. */
		public List<Component> components() {
			return List.of(new Component("structures", param(STRUCTURES_SHARE), param(STRUCTURES_LIFETIME_YEARS)),
					new Component("electromechanics", param(ELECTROMECHANICAL_SHARE), param(ELECTROMECHANICAL_LIFETIME_YEARS)),
					new Component("cabinsAndRopes", param(VEHICLES_AND_ROPES_SHARE), param(VEHICLES_AND_ROPES_LIFETIME_YEARS)));
		}
	}

	/** The parameters of one bus type. */
	public record BusCosts(String id, Map<String, Param> params) {

		public BusCosts {
			params = Map.copyOf(params);
		}

		/** The parameter of that name, or an exception that names the bus type and the parameter. */
		public Param param(String name) {
			Param p = params.get(name);
			if (p == null) {
				throw new IllegalArgumentException("bus type " + id + " has no cost parameter '" + name + "'");
			}
			return p;
		}

		public boolean has(String name) {
			return params.containsKey(name);
		}

		public Param purchasePrice() {
			return param(PURCHASE_PRICE);
		}

		public Param vehicleLifetimeYears() {
			return param(VEHICLE_LIFETIME_YEARS);
		}

		public Param spareRatio() {
			return param(SPARE_RATIO);
		}

		public Param overheadShareOfDirectCosts() {
			return param(OVERHEAD_SHARE_OF_DIRECT_COSTS);
		}

		/** Throws if the bus type has no operations rate; see {@link #missingLabourParameters()}. */
		public Param vehicleOperationsPerRevenueHour() {
			return param(VEHICLE_OPERATIONS_PER_REVENUE_HOUR);
		}

		public Param chargingInfrastructurePerBus() {
			return param(CHARGING_INFRASTRUCTURE_PER_BUS);
		}

		public Param vehicleMaintenancePerRevenueMile() {
			return param(VEHICLE_MAINTENANCE_PER_REVENUE_MILE);
		}

		public Param facilityMaintenancePerRevenueMile() {
			return param(FACILITY_MAINTENANCE_PER_REVENUE_MILE);
		}

		public Param maintenancePerVehicleYear() {
			return param(MAINTENANCE_PER_VEHICLE_YEAR);
		}

		public Param maintenancePerVehicleKm() {
			return param(MAINTENANCE_PER_VEHICLE_KM);
		}

		public Param fuelLitresPer100km() {
			return param(FUEL_LITRES_PER_100_KM);
		}

		public Param fuelPricePerLitre() {
			return param(FUEL_PRICE_PER_LITRE);
		}

		public Param kwhPerKm() {
			return param(KWH_PER_KM);
		}

		public Param electricityPricePerKWh() {
			return param(ELECTRICITY_PRICE_PER_KWH);
		}

		/** True if the bus type has the operations rate per revenue hour. */
		public boolean hasOperations() {
			return has(VEHICLE_OPERATIONS_PER_REVENUE_HOUR);
		}

		/** True if the bus type has one complete maintenance set. */
		public boolean hasMaintenance() {
			return MAINTENANCE_SETS.stream().anyMatch(set -> params.keySet().containsAll(set));
		}

		/**
		 * What a cost model cannot compute for this bus type: the operations rate and the maintenance, which the German presets
		 * leave to the scenario. Empty if the bus type is complete. A cost model reports a COSTS problem for a mapped line whose
		 * bus type has missing labour parameters.
		 */
		public List<String> missingLabourParameters() {
			List<String> missing = new ArrayList<>();
			if (!hasOperations()) {
				missing.add(VEHICLE_OPERATIONS_PER_REVENUE_HOUR);
			}
			if (!hasMaintenance()) {
				missing.add("a maintenance set: " + MAINTENANCE_SETS);
			}
			return missing;
		}

		/** True if the bus type has the US maintenance rates per revenue mile. */
		public boolean hasMaintenancePerRevenueMile() {
			return has(VEHICLE_MAINTENANCE_PER_REVENUE_MILE) && has(FACILITY_MAINTENANCE_PER_REVENUE_MILE);
		}

		/** True if the bus type has the diesel energy set (litres per 100 km and the diesel price). */
		public boolean isDiesel() {
			return has(FUEL_LITRES_PER_100_KM) && has(FUEL_PRICE_PER_LITRE);
		}
	}

	private final String currency;
	private final int priceYear;
	private final Finance finance;
	private final Map<String, CablecarCosts> cablecar;
	private final Map<String, BusCosts> busTypes;
	private final Map<String, String> lineTypes;
	private final PriceLevel cablecarPriceLevel;
	private final String defaultTechnology;
	private final String defaultBusType;
	private final AtomicInteger mappedLookups = new AtomicInteger();
	private final AtomicInteger defaultLookups = new AtomicInteger();
	private final Set<String> unmappedLogged = ConcurrentHashMap.newKeySet();

	CostParameters(String currency, int priceYear, Finance finance, Map<String, CablecarCosts> cablecar,
			Map<String, BusCosts> busTypes, Map<String, String> lineTypes, PriceLevel cablecarPriceLevel,
			String defaultTechnology, String defaultBusType) {
		this.currency = currency;
		this.priceYear = priceYear;
		this.finance = finance;
		this.cablecar = new TreeMap<>(cablecar);
		this.busTypes = new TreeMap<>(busTypes);
		this.lineTypes = new TreeMap<>(lineTypes);
		this.cablecarPriceLevel = cablecarPriceLevel;
		this.defaultTechnology = defaultTechnology;
		this.defaultBusType = defaultBusType;
	}

	static String key(String technology, PriceLevel level) {
		return technology + "/" + level;
	}

	public String currency() {
		return currency;
	}

	public int priceYear() {
		return priceYear;
	}

	public Finance finance() {
		return finance;
	}

	/** The price level of the cable car in this scenario. */
	public PriceLevel cablecarPriceLevel() {
		return cablecarPriceLevel;
	}

	/** The technology that costs a cable car line without one: {@code defaultTechnology} of the {@code scenario} element. */
	public String defaultTechnology() {
		return defaultTechnology;
	}

	/** The bus type of a transit line whose vehicle type no {@code lineType} maps: {@code defaultBusType} of the {@code scenario} element. */
	public String defaultBusType() {
		return defaultBusType;
	}

	/** The parameters of the technology at the price level; throws if the file has none. */
	public CablecarCosts cablecar(String technology, PriceLevel level) {
		CablecarCosts c = cablecar.get(key(technology, level));
		if (c == null) {
			throw new IllegalArgumentException("no cost parameters for the cable car technology '" + technology + "' at price level " + level);
		}
		return c;
	}

	/** The parameters of the technology at the scenario's price level. */
	public CablecarCosts cablecar(String technology) {
		return cablecar(technology, cablecarPriceLevel);
	}

	/** Every cable car block of the file, ordered by technology and price level. */
	public List<CablecarCosts> cablecarBlocks() {
		return List.copyOf(cablecar.values());
	}

	/** True if the file has parameters for the technology at the price level. */
	public boolean hasCablecar(String technology, PriceLevel level) {
		return cablecar.containsKey(key(technology, level));
	}

	/** The bus type of that id; throws if the file has none. */
	public BusCosts busType(String id) {
		BusCosts b = busTypes.get(id);
		if (b == null) {
			throw new IllegalArgumentException("no cost parameters for the bus type '" + id + "'");
		}
		return b;
	}

	public Set<String> busTypeIds() {
		return new TreeSet<>(busTypes.keySet());
	}

	/**
	 * The bus type of a transit line with that vehicle type: its {@code lineType} mapping, else {@link #defaultBusType()}.
	 * The default is a fallback: its first use for each vehicle type is logged with the rate of mapped and defaulted lookups
	 * so far, and {@link #busTypeFallbackSummary()} gives the rate at the end of a run.
	 */
	public BusCosts busTypeOfVehicleType(String vehicleType) {
		String mapped = lineTypes.get(vehicleType);
		if (mapped != null) {
			mappedLookups.incrementAndGet();
			return busType(mapped);
		}
		int defaulted = defaultLookups.incrementAndGet();
		if (unmappedLogged.add(vehicleType)) {
			LOG.warn("vehicle type '{}' has no lineType mapping in the cost file, so its lines are costed as bus type {} ({})",
					vehicleType, defaultBusType, busTypeFallbackSummary(defaulted));
		}
		return busType(defaultBusType);
	}

	/** The rate of lookups by mapping (primary) and by the default bus type (fallback) so far. */
	public String busTypeFallbackSummary() {
		return busTypeFallbackSummary(defaultLookups.get());
	}

	private String busTypeFallbackSummary(int defaulted) {
		int mapped = mappedLookups.get();
		return "bus type lookups: " + mapped + " by lineType mapping, " + defaulted + " by default";
	}

	/** The mapping of vehicle types to bus types, as the file gives it. */
	public Map<String, String> lineTypes() {
		return Map.copyOf(lineTypes);
	}
}
