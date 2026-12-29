"""Armour miniatures. Fourteen drawable pixels with one pixel of local-colour outline.
Lowercase marks shell panels, uppercase marks hardware and lining, digits a secondary dye.
"""
from . import armour as A, palette as P
from .icons import art, keys

# A slight turn towards the light leaves room to read a rail or a shield pivot on the right.
SHELL = (
    '.....feee', '...ggffeedd', '..gfeeeeeedc', '.ffeeeddddddc', '.feeeddddddcb',
    '.eddddddcccbba', 'dcbbbbbbbaaadc', 'ebAAAAAAABbedc', 'dbAAA...ACdedc',
    'cbA......Bdcc', '.b.......Ccb', '..C.....BDb', '...DCB4CB',
)
PLATE = (
    '..fe......ed', '..eDb....bdC', '..dBdcbbbcCB', '..EgfffffeeD',
    '..feeeeeeddc', '..fddddddedc', '.deedddddddcb', 'feefeeeeedddcb',
    'dcddcccdcccbba', 'efeeeeeddddccb', 'cddcccdcccbbaa', 'cddedddddcccb',
    '..cccccbbbb', '...baaaaab',
)
FULL = (
    '....feeee', '..gffeeeedd', '.gfefeeeeedc', '.feeeedddddcc', '.eeeeedddddcb',
    'DdcccccccccdbE', 'EeccccccccbdcD', 'CeccccccccbdcC', 'BeccccccccbdcB',
    'AeddddddddcdbA', '.feeeeddddcdb', '.edddddcccbcb', '..dcddccccbb', '...bccccbb',
)
VEST = (
    '.gfe......fed', '.efde....dddc', '.edgeddddedcc', '.defeeeedddcb',
    '.efddddddddcb', '.ffeedddddecc', '.eeddddcccdcb', 'decefeeedddcbc',
    'cbdddddccdcbbb', 'edcedddcccccba', 'dbddcccccccbbb', '.ceeeeeeddccb',
    '.ddbccccccbbb', '..bbbbaaabb',
)
ARMOUR = {
    'bump_helmet': (A.BLACK, P.IRON, SHELL, (
        (3,2,'bageageba'), (5,3,'FDDC','DEBC','cDBC'), (10,5,'DFDB','AACA'), (0,7,'..'), (0,8,'..'))),
    'riot_helmet': (A.OFFWHITE, A.BLACK, FULL, (
        (1,3,'DDDEEEEEDDCB','4W65543323DC','5634433232ED','3443332222DC','CDDDCCCCCCBB'),
        (2,8,'AAAAAAAAAB','AA......BB','A........B','C........B'), (1,12,'.C........B'), (2,13,'..DDDCCBB..'))),
    'steel_helmet': (P.OLIVE, P.LEATHER, SHELL, (
        (1,4,'dfgddeeedcdb'), (0,6,'gfffeeeeddddcb','cddcccbbbbbbba'), (0,8,'.dAAAAAABbccb'),
        (1,9,'.C.......B..'), (1,10,'.D.......C..'), (2,11,'.D......C..'), (3,12,'.DBCCBC.'))),
    'kevlar_helmet': (P.NAVY, A.BLACK, SHELL, (
        (1,3,'DCCDDDDCCCDB','A6554B5432AB','A5432A3221AA','gfffeeeeddcc'), (9,7,'Acded'), (10,9,'fdc'))),
    'press_helmet': (A.PRESS_BLUE, A.BLACK, SHELL, (
        (1,3,'WWWWWWWWWWc','WBWBwBwCBWd','WWWWWWWWWWc'),(10,7,'gfdc'), (10,8,'dfdc'), (10,9,'edd'))),
    '6b47_helmet': (A.EMR, P.OLIVE, SHELL, (
        (4,1,'FFEfeDD'), (2,2,'EDgfeCddd'), (1,4,'dfDDEEedCfdd'), (4,3,'543','323','122'),
        (9,5,'DBADC','AABAB'),(10,7,'dfEC','CcDb','EDc'))),
    'combat_helmet': (A.CARBON_BLACK, A.BLACK, SHELL, (
        (2,3,'Eec432dfdc','ddc312dcfe','cdb312bcdd'), (9,5,'6D4E3','ABACC'),
        (10,7,'EFDc','FDEB','ECCB','CBB'), (6,11,'BBBBA'),(5,10,'EC'))),
    'exfil_helmet': (A.COYOTE, A.BLACK, SHELL, (
        (5,0,'BEEBB','BCDDC'),(4,3,'EED','CAD','BDB'),(9,4,'cEFF','CABEF','dCACC'),
        (10,7,'fedD','efcC','ddcC','cbB'),(6,11,'AAAB'),(5,10,'DC'))),
    'mich_helmet': (A.MC_TAN, A.BLACK, SHELL, (
        (1,4,'DDEEEEDDDDDC','BBCBCBBBBBAA'), (4,3,'FEE','DAC','BBB'),(9,7,'bfee','bdec','ccc'))),
    'zsh_helmet': (A.FORTRESS, A.BLACK, FULL, (
        (1,3,'BCDEEEEECDDb','56W6654443BF','4654433322ED','3543332222BB','BCCCCCCCBAcc'),
        (1,8,'dAAAAAAABbcc','cAA......bcd','dA.......bc','cA.......cb','..C.....Cb.'),(3,13,'.CBBCCB..'))),
    'bastion_helmet': (A.DESERT, A.COYOTE, SHELL, (
        (3,1,'GGFFFEED'), (2,2,'FDDDDCDDDD'), (1,3,'FDCDDCBCDCEc','EDC222BBCCDc','DEB434ACBBCC'),
        (3,6,'BBC223BB'), (10,6,'4231','bdcB','dfdc','edeC','ccb'))),
    'altyn_helmet': (P.OLIVE, A.BLACK, FULL, (
        (1,3,'ggfffeedddcb'),(0,4,'FeddccccccdEEb'),(1,5,'EFEEEEDDCCBb','B655433221Bc',
        'B54W654333Bd','CBCCBCCBBBcb'),(11,9,'EdB','DDC','bBA'),(3,10,'gfeedddc'),(4,12,'bbbbbba'))),
    'maska_helmet': (A.FORTRESS, A.BLACK, FULL, (
        (1,3,'eebdeddddbdc'),(1,4,'gfggfffeeedc'),(1,5,'ededdddcdbcd'),(1,6,'ddcbbbbbcccd'),
        (1,7,'dAAAAAAAAcbc'),(1,8,'efefeeeeddcc'),(1,9,'fddedddddccb'),(2,11,'cdddcccbdc'),(4,13,'ccbbbba'))),
    'soft_vest': (A.BLACK, P.IRON, VEST, (
        (1,2,'ccff...bedcb'),(2,4,'deeeeedddc','ddc333ccdc','ccc222ccdc'), (0,8,'ggfccccccccede'),
        (0,9,'bccddddddccbba'), (2,11,'BBBBBBBBAA'),(3,13,'bbbaaaba'))),
    'module_3m': (A.OFFWHITE, A.BERET_RED, PLATE, (
        (2,1,'cEC....DCb'),(2,3,'fgeeeeeddc'), (2,4,'ffggffffde','eeddddfedc','fddeddefdc'),
        (0,8,'...dcdcdddc..'),(0,9,'.defffeeedccb.'),(0,10,'..bccddddcbb..'),(0,11,'..ddcccccbb..'),
        (0,12,'...baaabbb...'),(0,13,'.............'))),
    '6b2_vest': (A.KHAKI, P.LEATHER, VEST, (
        (3,1,'ede..edc'),(5,3,'BCBA','EECD'),(1,6,'ecdbdbebdbcc'),(2,7,'gggfffeddd','ddddddcccb'),
        (2,9,'dfddedddcc','dcdcdcdcbc','ecfddcdccb'))),
    'police_vest': (P.NAVY, A.BLACK, VEST, (
        (1,1,'feDb....bEdd'),(2,4,'AWWWWWWWCA','AWaWaWcbWA','BCCCCCCCCB'),(2,8,'cbceeeeddb'),(0,9,'ECBBCDCCBBBBDC'),
        (1,11,'fddfccedcddb'))),
    'press_vest': (A.PRESS_BLUE, A.BLACK, VEST, (
        (1,2,'feEeddddEdcc'),(2,4,'WWWWWWWWWW','WbWbcWbWbW','wwwwwwwwww'),
        (1,8,'gfecccccceec'),(1,9,'cdeddccddccb'),(1,11,'DCDEEDDDDCBC'))),
    '6b23_armor': (P.OLIVE, A.FORTRESS, VEST, (
        (3,0,'fg....ed'),(2,1,'CeeffeeedC'),(3,4,'EEFEEDDD','CccccbbB'),(2,7,'gfddedcddd','dcEBBBdbbc'),
        (0,9,'FDBcddeecccbCC'),(3,11,'eDDECDCd'),(4,13,'dfdddcb'),(4,12,'bcccccb'))),
    'jpc_carrier': (A.MC_TAN, A.BLACK, PLATE, (
        (2,0,'gD......Ef'),(2,1,'eCb....bdB'),(3,4,'fecccdde','dEBBBCCd'),(2,6,'dffefeeeed'),
        (0,7,'e.fdddcccdcb.d'),(0,8,'dcdfdffdffdcba'),(0,9,'g.egdfedeedc.b'), (0,10,'cbccdbcdcccbba'),(2,11,'dedddedccc'))),
    'plate_carrier': (A.COYOTE, A.BLACK, VEST, (
        (1,1,'CBDe....eCBB'), (3,3,'dfcccdec','fgfefeee','cddcdccb'),(2,6,'ddCbCbCbdc'),
        (2,7,'gffgfffeee','bdcbdcbdcb','ededededcd','cdcbdcbccb','dcdccbccbc'))),
    '6b45_armor': (A.EMR, P.OLIVE, VEST, (
        (3,0,'eE....Cd'),(3,1,'DBEEDCCB'), (1,3,'dgFCgffdDCdb'),(3,4,'eEEEDDbc','EEFDDCCB'),
        (1,7,'fDDDDEbEDCdc','edcedCbdDccc','ggffffeedeec','DBdDbdbCCDCb','ECEEDDCDBBbc'),
        (3,12,'dffedddc'),(4,13,'ccbccc'))),
    'slick_carrier': (A.CARBON_BLACK, A.BLACK, PLATE, (
        (2,1,'ed......dc'),(3,3,'gffffeed'), (3,4,'ceeddcdc','cbccccbb','ccccbbcb','ddeddccd'),
        (0,8,'fddeeeeeeddddc'),(0,9,'cbddddcccccbbb'),(0,10,'edddcbcccbcbbc'),(2,11,'cccccccccb'))),
    'iotv_armor': (A.DESERT, A.COYOTE, VEST, (
        (2,0,'de......ed'),(0,2,'ggDfgfeeeedDec','efCeFDDDDEdDCd','feBgfffeeecDCc','dbCedddddccCbc','cbCgfefeeedDBb'),
        (2,7,'CEDDDCCCBb','ggfffefeec','ddcdddcdcb','CDCDDCBCBB','cdddecccbb'),
        (0,12,'...deeeeecb..'),(3,13,'.ccddcc..'))),
    'heavy_armor': (A.FORTRESS, A.EMR, VEST, (
        (2,0,'ggee..ddec'),(1,1,'gfeDfeeEdedc'),(0,2,'fegBeeeeedCefd','geeCgfefeeCeec','dcDEEEEEEDCcbb',
        'feBfdddddccDCc','eccgfffeeecDdb','cbCECDCDCCDbba'),(1,8,'EdddddcdccDc','gfdfefededcd','cbcbbbcbbbbc'),
        (0,11,'..dfeeeeeccb..','....fededc....','....ccdccb....'))),
}


def draw(name):
    shell, trim, base, marks = ARMOUR[name]
    legend = keys(shell, trim, A.ALTYN_GLASS if name in ('altyn_helmet','zsh_helmet','riot_helmet','kevlar_helmet')
                  else P.IRON, W=A.OFFWHITE[6], w=A.OFFWHITE[5])
    rows = [list(row.ljust(14)) for row in base]
    while len(rows) < 14:
        rows.append(list('.' * 14))
    for x, y, *lines in marks:
        for i, line in enumerate(lines):
            assert x + len(line) <= 14 and y + i < 14, (name, line)
            rows[y + i][x:x + len(line)] = line
    return art('\n'.join(['.'] + ['.' + ''.join(row).replace(' ', '.') for row in rows] + ['.']), legend)

# Each row describes a cluster of leaves, bindings or a specific joint.
CAMOUFLAGE = {
    'ghillie_hood': (
        '....e.gF', '...EgffFdeE', '.EefeEGedDecd', '..fGfdddcdfD',
        '.EddeebBefdcB', 'egfCb202CcdDdC', 'DFdb11..1Dcbed', 'eD31.....2bDbc',
        'Ce2......0cBde', 'bD3.......cdCC', 'ed2.......2eDb', '.c1.......cDdd',
        '.d.........2c.', '............b.',
    ),
    'ghillie_jacket': (
        '...Ee....eE', '.eGfFfeEbEdD', '.Fe3FdEdeFdCd.', 'EdFe4eedCfGcbd',
        'FdCefDEeEd3dCb', 'efe2DdEe4DEdcc', 'bDd3eeCbEfeBbC', 'fCc2CfEeEdbDdc',
        'eDbDeEcdDcd2Be', '2e.3ddFE3Ccb2b', '.d.eddccdDe.c1', '.b.2cEefC2c.c',
        '....2cdBdb2', '....c..b.d',
    ),
    'ghillie_pants': (
        '...fFEdEDcC', '...C324DC2b', '..EgfdEEdDcC', '.Gfee3e2eDdeC',
        '.CedFd3EebDbC', '.feCeb2.ddCdc', '.e2deD..eCedd', '..DEe...CdbDc',
        '..eFE...ed3Dc', '.Egf3...2Deed', '..Feb...dfCdb', '..cC2...cCd2b',
        '..3db....dbc', '...2.....b',
    ),
    'ghillie_boots': (
        '', '..fDDe...eDdc', '.gefDb..fDeDC', '.EfGdC..DdbDc',
        '.cDe2b..dCeDb', '.FeEed..CFeCc', '.eCDdb..edbdC', '.Ce2Eb..Dde2c',
        '.edcdb..cDdbc', 'efdDcC.eDfDec', 'fgeeb2.dfeCdc', 'dcbcb1.EeCdb2',
        'LKKKKK.LKKKKK', '',
    ),
    'sniper_hood': (
        '...d.fgeEe', '..ggEefGfeD', '.FegEfdeDFecC', '.fdeeDcdEbDdc',
        'gFe3bbcb3bdeeD', 'DdE11000001Cdc', 'efbKHHK....2cC', 'DeEKYOK....2dB',
        'cebBKKc....deb', 'FeC3.......cCd', '.dbD.......eDB', '.C2.........cc',
        '..c.........b', '',
    ),
    'sniper_cloak': (
        '...fE....ff', '.EgEeDeeeFFdc', '.efD3ecdC58776', 'fEFd56666b7876',
        'EfC35EYXOb8775', 'ddED5KXXKb7754', 'Fed355555b56.5', 'eCC4333222b...',
        'bd2f654445d', 'cC.5dcddd43', '.e.2CDBDCb3', '.b.ccc23bCc', '....b...c.',
        '',
    ),
    'sniper_pants': (
        '...544HK433', '..5554544433', '..5O44434O33', '.EdO55335OdcC',
        '.FCX54..5XcDb', '.dDe43..3dCdC', '.ed534..4532d', '..455...4353',
        '..5dC3..3dC3', '..4Ec3..4ED3', '..4dd2..3cd2', '..3442..3432',
        '..C323..2c23', '..212...221',
    ),
}


def camo(name, pattern):
    cloth, leaf, dark, vest, _, fur, _, _, _ = A.SNIPER_BIOMES[pattern]
    legend = keys(cloth, leaf, vest if name.startswith('sniper_') else dark,
                  K=A.BLACK[1], L=A.BLACK[4], H=A.BLACK[5], Y=A.AI2_ORANGE[6], X=A.KITSUNE_RED[3],
                  O=A.AI2_ORANGE[3], **{str(i): fur[i - 2] for i in (6, 7, 8)})
    rows = CAMOUFLAGE[name]
    assert max(map(len, rows)) <= 14
    return art('\n'.join(['.'] + ['.' + row for row in rows] + ['.']), legend)
