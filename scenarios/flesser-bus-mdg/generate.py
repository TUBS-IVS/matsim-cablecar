"""Generate a scheduled-feeder case from Flesser et al. (2024), figures 3 and 4."""

import argparse
import gzip
import json
import math
import os
from pathlib import Path
import xml.etree.ElementTree as ET


ROOT = Path(__file__).resolve().parents[2]
GRID = ROOT / "scenarios/grid"
FIRST_ARRIVAL = 7 * 3600 + 30 * 60
BUS_TRAVEL_SECONDS = 210
# Paper tables 1 and 2 give demand and supply. Capacities are per direction.
SYSTEMS = {"MDG": (8, 8), "BDG": (15, 12), "TDG": (35, 21), "TDG-TRI": (20, 9)}
BOARDING_SECONDS = {"MDG": 0.9, "BDG": 0.9, "TDG": 0.9, "TDG-TRI": 0.8}
BOARDING_WINDOWS = {"MDG": 16, "BDG": 24, "TDG": 42, "TDG-TRI": 20}
FEEDERS = {"bus": (80, "bus"), "artbus": (100, "bus"), "brt": (200, "bus"),
           "tram": (500, "tram"), "subway": (900, "subway"), "rail": (1200, "rail")}
HEADWAYS = {"MDG": (1, 2, 3, 7.5, 15, 20), "BDG": (1, 1, 3, 5, 10, 15),
            "TDG": (1, 1, 3, 5, 7.5, 10), "TDG-TRI": (1, 1, 2, 3, 5, 7.5)}
AREAS = {"MDG": (360, 12, 160, 300, 250, 340), "BDG": (90, 450, 40, 540, 470, 410),
         "TDG": (0, 0, 30, 120, 660, 630), "TDG-TRI": (0, 0, 20, 680, 1000, 880)}


def scheduled_arrivals(headway):
    # First pulse in the labelled minute of the first headway.
    first = FIRST_ARRIVAL + (math.ceil(headway) - 1) * 60
    return range(first, FIRST_ARRIVAL + 3600, round(headway * 60))


def clock(seconds):
    return f"{seconds // 3600:02}:{seconds // 60 % 60:02}:{seconds % 60:02}"


def write_xml(path, root, dtd=None):
    compressed = path.suffix == ".gz"
    with (gzip.GzipFile(path, "wb", mtime=0) if compressed else path.open("wb")) as stream:
        stream.write(b'<?xml version="1.0" encoding="UTF-8"?>\n')
        if dtd:
            stream.write(f'<!DOCTYPE {root.tag} SYSTEM "http://www.matsim.org/files/dtd/{dtd}">\n'.encode())
        ET.indent(root)
        ET.ElementTree(root).write(stream, encoding="utf-8")


def trip_leg(plan, mode, **kwargs):
    leg = ET.SubElement(plan, "leg", mode=mode, **kwargs)
    attributes = ET.SubElement(leg, "attributes")
    ET.SubElement(attributes, "attribute", {"name": "routingMode", "class": "java.lang.String"}).text = "pt"
    return leg


def pt_leg(plan, start, end, line, route, access, egress):
    leg = trip_leg(plan, "pt")
    path = ET.SubElement(leg, "route", type="default_pt", start_link=start, end_link=end)
    path.text = json.dumps(dict(transitLineId=line, transitRouteId=route,
                                accessFacilityId=access, egressFacilityId=egress))


def passenger(population, person_id, departure):
    plan = ET.SubElement(ET.SubElement(population, "person", id=person_id), "plan", selected="yes")
    ET.SubElement(plan, "activity", type="h", link="2111", x="1010", y="1000", end_time=clock(departure - 20))
    pt_leg(plan, "2111", "1112", "feeder", "F", "F0", "FA")
    # Two distinct MATSim network links at identical coordinates. No independent walk-in demand.
    ET.SubElement(plan, "activity", type="pt interaction", link="1112", x="1050", y="2000", max_dur="00:00:00")
    leg = trip_leg(plan, "walk", trav_time="00:00:00")
    ET.SubElement(leg, "route", type="generic", start_link="1112", end_link="cc_AB_0",
                  distance="0", trav_time="00:00:00")
    ET.SubElement(plan, "activity", type="pt interaction", link="cc_AB_0", x="1050", y="2000", max_dur="00:00:00")
    pt_leg(plan, "cc_AB_0", "cc_AB_1", "cc_L1", "cc_AB", "cc_AB_A", "cc_AB_B")
    ET.SubElement(plan, "activity", type="w", link="cc_AB_1", x="2500", y="2500")


def generate(directory, system="MDG", feeder="bus", headway=None, *, arrivals=None, transfers_per_arrival=None):
    directory.mkdir(parents=True, exist_ok=True)
    config = ET.parse(GRID / "config.xml").getroot()
    seats, interval = SYSTEMS[system]
    load, mode = FEEDERS[feeder]
    transfers = load if transfers_per_arrival is None else transfers_per_arrival
    if not 1 <= transfers <= load:
        raise ValueError(f"{feeder}: expected 1 to {load} transfers per arrival, got {transfers}")
    if headway is None:
        headway = HEADWAYS[system][list(FEEDERS).index(feeder)]
    if arrivals is None:
        arrivals = scheduled_arrivals(headway)
    cars = ET.parse(Path(__file__).with_name("cablecar.xml")).getroot()
    cabin_id = f"cabin{seats}"
    cars.find("cabinType").attrib.update(id=cabin_id, capacity=str(seats))
    line = cars.find("line")
    line.set("cabinType", cabin_id)
    route = line.find("route")
    cars.find("serviceTimeProfile[@id='board']").set("value", str(BOARDING_SECONDS[system]))
    boarding_window = BOARDING_WINDOWS[system]
    route.attrib.update(headwaySeconds=str(interval), firstDeparture=clock(7 * 3600 + boarding_window))
    route.find("stop[@station='A']").attrib.update(boardingClose=str(boarding_window), ropeCoupling=str(boarding_window))
    route.find("stop[@station='B']").set("alightingClose", str(max(12, math.ceil(0.5 * seats) + 2)))
    # Allow all passengers to finish even for headways shorter than the reference headway.
    batch_service = math.ceil(transfers / seats) * interval
    end = max(9 * 3600 + 1800, arrivals[-1] + batch_service + 300,
              arrivals[0] + len(arrivals) * batch_service + 300)
    route.set("lastDeparture", clock(max(10 * 3600, end - 120)))
    settings = {
        "controller": {"outputDirectory": "output/flesser-bus-mdg/run-bus", "overwriteFiles": "failIfDirectoryExists",
                       "compressionType": "gzip", "lastIteration": "0"},
        "network": {"inputNetworkFile": os.path.relpath(GRID / "network.xml", directory).replace(os.sep, "/")},
        "SBBPt": {"deterministicServiceModes": f"{mode},cablecar"},
        "cablecar": {"cablecarFile": "cablecar.xml", "boardingModel": "fifo"},
        "plans": {"inputPlansFile": "population.xml.gz"},
        "qsim": {"endTime": clock(end)},
    }
    for module, params in settings.items():
        for key, value in params.items():
            config.find(f"module[@name='{module}']/param[@name='{key}']").set("value", value)

    schedule = ET.parse(GRID / "transitSchedule.xml").getroot()
    for line in schedule.findall("transitLine"):
        if line.get("id") != "feeder":
            schedule.remove(line)
    stops = schedule.find("transitStops")
    for stop in list(stops):
        if stop.get("id") == "FA":
            stop.attrib.update(x="1050", y="2000")
        elif stop.get("id") != "F0":
            stops.remove(stop)
    departures = schedule.find("transitLine/transitRoute/departures")
    schedule.find("transitLine/transitRoute/transportMode").text = mode
    departures.clear()

    namespace = "http://www.matsim.org/files/dtd"
    ET.register_namespace("", namespace)
    ET.register_namespace("xsi", "http://www.w3.org/2001/XMLSchema-instance")
    vehicles = ET.parse(GRID / "transitVehicles.xml").getroot()
    for element in list(vehicles):
        if element.tag != f"{{{namespace}}}vehicleType" or element.get("id") != "bus":
            vehicles.remove(element)
    # A full bus delivers a single batch to the station in the analytical model.
    bus_type = vehicles.find(f"{{{namespace}}}vehicleType")
    bus_type.set("id", feeder)
    # Only the total capacity enters this experiment. Keep the grid bus's seating for its 80-place case.
    bus_type.find(f"{{{namespace}}}capacity").set("standingRoomInPersons", str(load - 50))
    attributes = ET.Element(f"{{{namespace}}}attributes")
    bus_type.insert(0, attributes)
    for key in ("accessTimeInSecondsPerPerson", "egressTimeInSecondsPerPerson"):
        ET.SubElement(attributes, f"{{{namespace}}}attribute", {"name": key, "class": "java.lang.Double"}).text = "0.0"
    population = ET.Element("population")
    for batch, arrival in enumerate(arrivals):
        departure = arrival - BUS_TRAVEL_SECONDS
        vehicle = f"{feeder}_{batch:02}"
        ET.SubElement(vehicles, f"{{{namespace}}}vehicle", id=vehicle, type=feeder)
        ET.SubElement(departures, "departure", id=vehicle, departureTime=clock(departure), vehicleRefId=vehicle)
        for index in range(transfers):
            passenger(population, f"p{batch:02}_{index:02}", departure)

    write_xml(directory / "config.xml", config, "config_v2.dtd")
    write_xml(directory / "transitSchedule.xml", schedule, "transitSchedule_v2.dtd")
    write_xml(directory / "transitVehicles.xml", vehicles)
    write_xml(directory / "population.xml.gz", population, "population_v6.dtd")
    with (directory / "cablecar.xml").open("wb") as stream:
        stream.write(b'<?xml version="1.0" encoding="UTF-8"?>\n<!DOCTYPE cablecar SYSTEM "cablecar_v1.dtd">\n')
        ET.ElementTree(cars).write(stream, encoding="utf-8")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path)
    parser.add_argument("--system", choices=SYSTEMS, default="MDG")
    parser.add_argument("--feeder", choices=FEEDERS, default="bus")
    parser.add_argument("--headway", type=float, choices=(1, 2, 3, 5, 7.5, 10, 15, 20, 30))
    args = parser.parse_args()
    generate(args.directory.resolve(), args.system, args.feeder, args.headway)
