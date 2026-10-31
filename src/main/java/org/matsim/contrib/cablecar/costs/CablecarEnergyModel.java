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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import org.matsim.contrib.cablecar.costs.CostParameters.CablecarCosts;
import org.matsim.contrib.cablecar.costs.CostParameters.PriceLevel;

/**
 * The hourly electric energy of a cable car line (design section 12.3).
 *
 * <p>
 * The physics mode is the steady-state model of Szlosarek et al. (2019), per clock hour {@code h}, over the operating
 * seconds {@code t(h)} of the hour (3,600 in a whole hour of operation):
 *
 * <pre>
 * m_mov(h)  = ropeMass * 2L + cabinsInService(h) * (cabinMass + passengersPerCabin(h) * paxMass)
 * mu(v)     = rollingResistanceBase + rollingResistancePerMps * v
 * P_roll(h) = mu(v) * g * m_mov(h) * v * (1 + airDragShareOfRolling)
 * P_grav(h) = g * paxMass * sum over sections of dh_s * (up_s(h) - down_s(h)) / t(h)
 * P_el(h)   = (max(calibrationFactor * P_roll + P_grav, 0) + stations * stationAux) / driveEfficiency
 *             - regenEnabled * regenEfficiency * max(-(calibrationFactor * P_roll + P_grav), 0)
 * kWh(h)    = P_el(h) * t(h) / 3600
 * </pre>
 *
 * The calibration factor scales the rolling term only (coordinator's call, 2026-10-30). {@code P_el} is signed: a
 * negative hour is a net feed-in. The powers are averages over the operating part of the hour, and the energy is that
 * power times the operating time, so in an hour the line runs only partly the passengers of the hour count once.
 *
 * The passengers per cabin are the passengers on the line at one time (the persons of the hour times the section length
 * over the rope speed, over {@code t(h)}) divided by the cabins in service. The other two modes are quick estimates:
 * {@link Mode#PER_CABIN_HOUR} (a rate times the cabins in service) and {@link Mode#KW_PER_KM} (a rate times the line
 * length), each power times the operating time. The cost file selects
 * the mode and the regeneration per technology ({@code energyMode} and {@code regeneration} of a {@code cablecar} block);
 * the defaults are the physics mode without regeneration.
 */
public final class CablecarEnergyModel {

	private static final Logger LOG = LogManager.getLogger(CablecarEnergyModel.class);

	private static final double G = 9.81;
	private static final double SECONDS_PER_HOUR = 3600.0;

	private CablecarEnergyModel() {
	}

	/** The way the energy of an hour is computed; the attribute {@code energyMode} of a {@code cablecar} block selects it. */
	public enum Mode {
		/** The steady-state model of Szlosarek et al. (2019), the default. */
		PHYSICS("physics"),
		/** {@code kwhPerCabinHour} times the cabins in service. */
		PER_CABIN_HOUR("perCabinHour"),
		/** {@code kwPerKmOfLine} times the line length. */
		KW_PER_KM("kwPerKm");

		private final String id;

		Mode(String id) {
			this.id = id;
		}

		/** The word of the cost file, for example {@code perCabinHour}. */
		public String id() {
			return id;
		}

		/** The mode of a word of the cost file, or empty. */
		public static Optional<Mode> parse(String id) {
			for (Mode m : values()) {
				if (m.id.equals(id)) {
					return Optional.of(m);
				}
			}
			return Optional.empty();
		}
	}

	/**
	 * The passengers of one section in one clock hour. A section is a stretch of the line between two stations, seen
	 * from both directions at once.
	 *
	 * @param sectionId the section, the key of {@link EnergyInputs#sectionHeightDifferenceM()}
	 * @param hour the clock hour
	 * @param upPassengers the passengers travelling towards the higher end of the section in that hour
	 * @param downPassengers the passengers travelling towards the lower end in that hour
	 * @param lengthM the length of the section in metres
	 */
	public record SectionHourLoad(String sectionId, int hour, double upPassengers, double downPassengers, double lengthM) {
	}

	/**
	 * What the model needs from the run.
	 *
	 * @param lineLengthM the length of the line in metres (one direction)
	 * @param stations the number of stations
	 * @param cabinsInService the cabins in service by clock hour, the average over the operating part of the hour (not a
	 *            whole number in general); an hour without an entry has none
	 * @param operatingSeconds the seconds of each clock hour in which the line runs, at most 3,600; an hour without an entry
	 *            runs the whole hour
	 * @param ropeSpeedMps the rope speed in m/s
	 * @param loads the section loads of the hours; an hour without a load has no passengers
	 * @param sectionHeightDifferenceM the height difference of a section in metres, positive when the "up" end is higher;
	 *            a section without an entry is flat
	 * @param firstHour the first clock hour of operation
	 * @param lastHour the last clock hour of operation, inclusive
	 */
	public record EnergyInputs(double lineLengthM, int stations, Map<Integer, Double> cabinsInService,
			Map<Integer, Double> operatingSeconds, double ropeSpeedMps, List<SectionHourLoad> loads,
			Map<String, Double> sectionHeightDifferenceM, int firstHour, int lastHour) {

		public EnergyInputs {
			if (!(ropeSpeedMps > 0)) {
				throw new IllegalArgumentException("the rope speed must be positive, but is " + ropeSpeedMps + " m/s");
			}
			if (firstHour > lastHour) {
				throw new IllegalArgumentException("the first hour " + firstHour + " is after the last hour " + lastHour);
			}
			cabinsInService.forEach((hour, cabins) -> {
				if (!(cabins >= 0) || Double.isInfinite(cabins)) {
					throw new IllegalArgumentException("the cabins in service of hour " + hour + " must be finite and at least 0, but are "
							+ cabins);
				}
			});
			operatingSeconds.forEach((hour, seconds) -> {
				if (!(seconds >= 0 && seconds <= SECONDS_PER_HOUR)) {
					throw new IllegalArgumentException("the operating seconds of hour " + hour + " must lie in [0, 3600], but are "
							+ seconds);
				}
			});
			cabinsInService = Map.copyOf(cabinsInService);
			operatingSeconds = Map.copyOf(operatingSeconds);
			loads = List.copyOf(loads);
			sectionHeightDifferenceM = Map.copyOf(sectionHeightDifferenceM);
		}

		/** The same cabins in service in every hour from the first to the last, each hour run in full. */
		public EnergyInputs(double lineLengthM, int stations, double cabinsInService, double ropeSpeedMps, List<SectionHourLoad> loads,
				Map<String, Double> sectionHeightDifferenceM, int firstHour, int lastHour) {
			this(lineLengthM, stations, everyHour(cabinsInService, firstHour, lastHour), Map.of(), ropeSpeedMps, loads,
					sectionHeightDifferenceM, firstHour, lastHour);
		}

		/** The cabins in service in the clock hour; 0 for an hour without an entry. */
		public double cabinsInService(int hour) {
			return cabinsInService.getOrDefault(hour, 0.0);
		}

		/** The seconds of the clock hour in which the line runs; 3,600 for an hour without an entry. */
		public double operatingSeconds(int hour) {
			return operatingSeconds.getOrDefault(hour, SECONDS_PER_HOUR);
		}

		private static Map<Integer, Double> everyHour(double cabins, int firstHour, int lastHour) {
			Map<Integer, Double> byHour = new HashMap<>();
			for (int hour = firstHour; hour <= lastHour; hour++) {
				byHour.put(hour, cabins);
			}
			return byHour;
		}
	}

	/**
	 * The parameters of the model, with the names of the parameter file.
	 *
	 * @param mode the mode
	 * @param rollingResistanceBase the base of mu
	 * @param rollingResistancePerMps the speed term of mu in s/m
	 * @param driveEfficiency the efficiency of the drive
	 * @param airDragShareOfRolling the air resistance as a share of the rolling power
	 * @param paxMassKg the mass of a passenger
	 * @param cabinMassKg the mass of a cabin
	 * @param ropeMassKgPerM the mass of the rope per metre
	 * @param stationAuxKw the auxiliary power per station
	 * @param calibrationFactor the factor of the technology
	 * @param regenEnabled whether regeneration is switched on
	 * @param regenEfficiency the share of the downhill power that is fed back
	 * @param kwhPerCabinHour the rate of {@link Mode#PER_CABIN_HOUR}
	 * @param kwPerKmOfLine the rate of {@link Mode#KW_PER_KM}
	 */
	public record EnergyParameters(Mode mode, double rollingResistanceBase, double rollingResistancePerMps, double driveEfficiency,
			double airDragShareOfRolling, double paxMassKg, double cabinMassKg, double ropeMassKgPerM, double stationAuxKw,
			double calibrationFactor, boolean regenEnabled, double regenEfficiency, double kwhPerCabinHour, double kwPerKmOfLine) {

		/**
		 * The parameters of the technology at the price level, with the energy mode and the regeneration of its block. The reader
		 * has checked that the block gives the inputs of its mode; an input that another mode needs and the block lacks is
		 * {@code NaN}, and the mode never reads it.
		 */
		public static EnergyParameters of(CostParameters costs, String technology, PriceLevel level) {
			CablecarCosts c = costs.cablecar(technology, level);
			return new EnergyParameters(c.energyMode(), value(c, CostParameters.ROLLING_RESISTANCE_BASE),
					value(c, CostParameters.ROLLING_RESISTANCE_PER_MPS), value(c, CostParameters.DRIVE_EFFICIENCY),
					value(c, CostParameters.AIR_DRAG_SHARE_OF_ROLLING), value(c, CostParameters.PAX_MASS_KG),
					value(c, CostParameters.CABIN_MASS_KG), value(c, CostParameters.ROPE_MASS_KG_PER_M),
					value(c, CostParameters.STATION_AUX_KW), value(c, CostParameters.CALIBRATION_FACTOR), c.regeneration(),
					value(c, CostParameters.REGEN_EFFICIENCY), value(c, CostParameters.KWH_PER_CABIN_HOUR),
					value(c, CostParameters.KW_PER_KM_OF_LINE));
		}

		private static double value(CablecarCosts c, String name) {
			return c.has(name) ? c.param(name).value() : Double.NaN;
		}

		/** The parameters of the technology at the scenario's price level. */
		public static EnergyParameters of(CostParameters costs, String technology) {
			return of(costs, technology, costs.cablecarPriceLevel());
		}

		public EnergyParameters withMode(Mode newMode) {
			return new EnergyParameters(newMode, rollingResistanceBase, rollingResistancePerMps, driveEfficiency, airDragShareOfRolling,
					paxMassKg, cabinMassKg, ropeMassKgPerM, stationAuxKw, calibrationFactor, regenEnabled, regenEfficiency,
					kwhPerCabinHour, kwPerKmOfLine);
		}

		public EnergyParameters withRegeneration(boolean enabled) {
			return new EnergyParameters(mode, rollingResistanceBase, rollingResistancePerMps, driveEfficiency, airDragShareOfRolling,
					paxMassKg, cabinMassKg, ropeMassKgPerM, stationAuxKw, calibrationFactor, enabled, regenEfficiency, kwhPerCabinHour,
					kwPerKmOfLine);
		}

		public EnergyParameters withCalibrationFactor(double factor) {
			return new EnergyParameters(mode, rollingResistanceBase, rollingResistancePerMps, driveEfficiency, airDragShareOfRolling,
					paxMassKg, cabinMassKg, ropeMassKgPerM, stationAuxKw, factor, regenEnabled, regenEfficiency, kwhPerCabinHour,
					kwPerKmOfLine);
		}
	}

	/**
	 * The energy of one clock hour. In the empirical modes only {@code pElKw} and {@code kWh} are set. The powers are
	 * averages over the operating part of the hour.
	 *
	 * @param hour the clock hour
	 * @param pRollKw the rolling and air resistance power, before calibration (the factor is applied inside {@code pElKw})
	 * @param pGravKw the gravity power of the net upward flow; negative when more passengers go down
	 * @param pAuxKw the auxiliary power of the stations
	 * @param pElKw the electric power of the hour, after calibration and regeneration; signed, negative is net feed-in
	 * @param regeneratedKw the power fed back, zero when regeneration is off
	 * @param kWh the energy of the hour, {@code pElKw} over the operating seconds of the hour
	 */
	public record HourEnergy(int hour, double pRollKw, double pGravKw, double pAuxKw, double pElKw, double regeneratedKw, double kWh) {
	}

	/** The energy of every clock hour from the first to the last hour of the inputs. */
	public static List<HourEnergy> perHour(EnergyInputs inputs, EnergyParameters parameters) {
		warnAboutLoads(inputs);
		Map<Integer, List<SectionHourLoad>> byHour = new HashMap<>();
		for (SectionHourLoad l : inputs.loads()) {
			byHour.computeIfAbsent(l.hour(), h -> new ArrayList<>()).add(l);
		}
		List<HourEnergy> result = new ArrayList<>();
		for (int hour = inputs.firstHour(); hour <= inputs.lastHour(); hour++) {
			double seconds = inputs.operatingSeconds(hour);
			if (!(seconds > 0)) {
				// the line does not run in this hour: no power and no energy
				result.add(new HourEnergy(hour, 0, 0, 0, 0, 0, 0));
				continue;
			}
			result.add(switch (parameters.mode()) {
				case PHYSICS -> physics(hour, seconds, byHour.getOrDefault(hour, List.of()), inputs, parameters);
				case PER_CABIN_HOUR -> empirical(hour, seconds, parameters.kwhPerCabinHour() * inputs.cabinsInService(hour));
				case KW_PER_KM -> empirical(hour, seconds, parameters.kwPerKmOfLine() * inputs.lineLengthM() / 1000.0);
			});
		}
		return result;
	}

	/** Warns once per call about loads whose section has no height (when heights are given) and loads outside the hour range. */
	private static void warnAboutLoads(EnergyInputs in) {
		Set<String> noHeight = new TreeSet<>();
		int outside = 0;
		for (SectionHourLoad l : in.loads()) {
			if (!in.sectionHeightDifferenceM().isEmpty() && !in.sectionHeightDifferenceM().containsKey(l.sectionId())) {
				noHeight.add(l.sectionId());
			}
			if (l.hour() < in.firstHour() || l.hour() > in.lastHour()) {
				outside++;
			}
		}
		if (!noHeight.isEmpty()) {
			LOG.warn("energy model: no height difference for the sections {}; they are taken as flat", noHeight);
		}
		if (outside > 0) {
			LOG.warn("energy model: {} section loads lie outside the hours {} to {} and are ignored", outside, in.firstHour(), in.lastHour());
		}
	}

	/** A power of the operating part of the hour and its energy over the {@code seconds} the line runs. */
	private static HourEnergy empirical(int hour, double seconds, double kw) {
		return new HourEnergy(hour, 0, 0, 0, kw, 0, kw * (seconds / SECONDS_PER_HOUR));
	}

	/**
	 * The powers averaged over the {@code seconds} the line runs in the hour: the persons of the hour ride and climb within
	 * them, so their share of the energy does not depend on how much of the hour the line runs.
	 */
	private static HourEnergy physics(int hour, double seconds, List<SectionHourLoad> loads, EnergyInputs in, EnergyParameters p) {
		double v = in.ropeSpeedMps();
		double passengersOnLine = 0;
		double netUpMetres = 0;
		for (SectionHourLoad l : loads) {
			passengersOnLine += (l.upPassengers() + l.downPassengers()) / seconds * l.lengthM() / v;
			netUpMetres += (l.upPassengers() - l.downPassengers()) * in.sectionHeightDifferenceM().getOrDefault(l.sectionId(), 0.0);
		}
		double cabins = in.cabinsInService(hour);
		double passengersPerCabin = cabins > 0 ? passengersOnLine / cabins : 0;
		double massKg = p.ropeMassKgPerM() * 2 * in.lineLengthM() + cabins * (p.cabinMassKg() + passengersPerCabin * p.paxMassKg());
		double mu = p.rollingResistanceBase() + p.rollingResistancePerMps() * v;
		double pRollKw = mu * G * massKg * v * (1 + p.airDragShareOfRolling()) / 1000.0;
		double pGravKw = G * p.paxMassKg() * netUpMetres / seconds / 1000.0;
		double pAuxKw = in.stations() * p.stationAuxKw();
		double mechanical = p.calibrationFactor() * pRollKw + pGravKw;
		double regeneratedKw = p.regenEnabled() ? p.regenEfficiency() * Math.max(-mechanical, 0) : 0;
		double pElKw = (Math.max(mechanical, 0) + pAuxKw) / p.driveEfficiency() - regeneratedKw;
		return new HourEnergy(hour, pRollKw, pGravKw, pAuxKw, pElKw, regeneratedKw, pElKw * (seconds / SECONDS_PER_HOUR));
	}
}
